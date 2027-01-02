package com.dollchestra.aperire.ui.library

import android.icu.text.Transliterator
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfIndexLocale
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfTextBucketResolver
import com.dollchestra.aperire.domain.library.bookshelfTextBucketResolver
import com.dollchestra.aperire.domain.library.groupAverageReadingProgress
import com.dollchestra.aperire.domain.library.groupTotalFileSize
import com.dollchestra.aperire.domain.library.groupTotalWordCount
import com.dollchestra.aperire.domain.library.parsePublishDateSortKey
import com.dollchestra.aperire.domain.library.resolveBookSortText
import com.dollchestra.aperire.domain.library.resolveBookshelfIndexLocale
import com.dollchestra.aperire.domain.library.resolveGroupSortText
import com.dollchestra.aperire.ui.components.ungroupedSectionLabelRes
import com.dollchestra.aperire.ui.components.currentJavaLocale
import com.dollchestra.aperire.ui.components.rememberDateFormatter
import java.math.BigDecimal
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

internal const val MISSING_DATE_BUCKET = "—"
internal const val DEFAULT_PINNED_BUCKET_LABEL = "Pinned"
internal const val DATE_SKELETON_YEAR_MONTH = "yyyyMMM"
internal const val DATE_SKELETON_MONTH_DAY = "MMMd"
private const val NO_LATIN_SENTINEL = '\u0000'

private val PinyinTransliterator: ThreadLocal<Transliterator?> = ThreadLocal.withInitial {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        runCatching { Transliterator.getInstance("Any-Latin; Latin-ASCII") }.getOrNull()
    } else {
        null
    }
}

private val CharLatinInitialCache = ConcurrentHashMap<Char, Char>()

private fun resolveAndroidLatinInitial(ch: Char): Char? {
    val cached = CharLatinInitialCache.computeIfAbsent(ch) { target ->
        val rawStr = target.toString()
        val latinized = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            PinyinTransliterator.get()?.transliterate(rawStr)
        } else {
            null
        } ?: Normalizer.normalize(rawStr, Normalizer.Form.NFD)
        latinized.firstOrNull { it in 'a'..'z' || it in 'A'..'Z' }
            ?.uppercaseChar()
            ?: NO_LATIN_SENTINEL
    }
    return cached.takeIf { it != NO_LATIN_SENTINEL }
}

private val AndroidPinyinBucketResolver: BookshelfTextBucketResolver =
    bookshelfTextBucketResolver(BookshelfIndexLocale.Pinyin, ::resolveAndroidLatinInitial)

private val AndroidJapaneseBucketResolver: BookshelfTextBucketResolver =
    bookshelfTextBucketResolver(BookshelfIndexLocale.Japanese)

internal fun androidBookshelfTextBucketResolver(
    indexLocale: BookshelfIndexLocale,
): BookshelfTextBucketResolver = when (indexLocale) {
    BookshelfIndexLocale.Pinyin -> AndroidPinyinBucketResolver
    BookshelfIndexLocale.Japanese -> AndroidJapaneseBucketResolver
}

internal sealed interface BookshelfFastScrollMode {
    data class Sorted(
        val sortBy: BookshelfSortBy,
        val groupBy: BookshelfGroupBy = BookshelfGroupBy.None,
    ) : BookshelfFastScrollMode

    data object SeriesVolume : BookshelfFastScrollMode

    data object SearchRelevance : BookshelfFastScrollMode
}

internal fun extractTextIndexBucket(
    raw: String,
    indexLocale: BookshelfIndexLocale,
    bucketResolver: BookshelfTextBucketResolver = androidBookshelfTextBucketResolver(indexLocale),
): String = bucketResolver.resolveBucket(raw).label

internal fun formatPublishDateBucket(raw: String?): String =
    parsePublishDateSortKey(raw)?.formatBucketLabel() ?: MISSING_DATE_BUCKET

internal fun buildBookshelfFastScrollLabels(
    items: List<BookshelfDisplayItem>,
    mode: BookshelfFastScrollMode,
    yearMonthFormatter: DateTimeFormatter,
    monthDayFormatter: DateTimeFormatter = yearMonthFormatter,
    ungroupedLabelResolver: (BookshelfGroupBy) -> String,
    readingProgressByBookId: Map<Long, Float> = emptyMap(),
    indexLocale: BookshelfIndexLocale = BookshelfIndexLocale.Pinyin,
    bucketResolver: BookshelfTextBucketResolver = androidBookshelfTextBucketResolver(indexLocale),
    zoneId: ZoneId = ZoneId.systemDefault(),
    pinnedLabel: String = DEFAULT_PINNED_BUCKET_LABEL,
): List<String> {
    if (items.isEmpty()) return emptyList()

    val hasSections = items.any { it is BookshelfDisplayItem.SectionHeader }
    if (hasSections) {
        var currentSection = ""
        return List(items.size) { index ->
            when (val item = items[index]) {
                is BookshelfDisplayItem.SectionHeader -> {
                    currentSection = item.title ?: ungroupedLabelResolver(item.subGroupType)
                    currentSection
                }
                else -> currentSection
            }
        }
    }

    return when (mode) {
        BookshelfFastScrollMode.SearchRelevance -> buildPositionFallbackLabels(items.size)
        BookshelfFastScrollMode.SeriesVolume -> buildSeriesVolumeFastScrollLabels(
            items = items,
            indexLocale = indexLocale,
            bucketResolver = bucketResolver,
            ungroupedLabelResolver = ungroupedLabelResolver,
        )
        is BookshelfFastScrollMode.Sorted -> buildSortedFastScrollLabels(
            items = items,
            mode = mode,
            yearMonthFormatter = yearMonthFormatter,
            monthDayFormatter = monthDayFormatter,
            ungroupedLabelResolver = ungroupedLabelResolver,
            readingProgressByBookId = readingProgressByBookId,
            indexLocale = indexLocale,
            bucketResolver = bucketResolver,
            zoneId = zoneId,
            pinnedLabel = pinnedLabel,
        )
    }
}

private fun buildSeriesVolumeFastScrollLabels(
    items: List<BookshelfDisplayItem>,
    indexLocale: BookshelfIndexLocale,
    bucketResolver: BookshelfTextBucketResolver,
    ungroupedLabelResolver: (BookshelfGroupBy) -> String,
): List<String> = List(items.size) { index ->
    when (val item = items[index]) {
        is BookshelfDisplayItem.SingleBook ->
            formatSeriesVolumeLabel(item.book.seriesPosition)
                ?: resolveTitleFallbackBucket(item, indexLocale, bucketResolver, ungroupedLabelResolver)
        is BookshelfDisplayItem.Group ->
            extractTextIndexBucket(item.group.name, indexLocale, bucketResolver)
        is BookshelfDisplayItem.SectionHeader ->
            item.title ?: ungroupedLabelResolver(item.subGroupType)
    }
}

private fun buildSortedFastScrollLabels(
    items: List<BookshelfDisplayItem>,
    mode: BookshelfFastScrollMode.Sorted,
    yearMonthFormatter: DateTimeFormatter,
    monthDayFormatter: DateTimeFormatter,
    ungroupedLabelResolver: (BookshelfGroupBy) -> String,
    readingProgressByBookId: Map<Long, Float>,
    indexLocale: BookshelfIndexLocale,
    bucketResolver: BookshelfTextBucketResolver,
    zoneId: ZoneId,
    pinnedLabel: String,
): List<String> {
    val hasGroups = mode.groupBy != BookshelfGroupBy.None &&
        items.any { it is BookshelfDisplayItem.Group }
    val ungroupedPrefix = if (hasGroups) ungroupedLabelResolver(mode.groupBy) else null
    val hasPinnedItems = items.any { it.isPinned }
    val hasUnpinnedItems = items.any { !it.isPinned }
    val usePinnedBucket = hasPinnedItems && hasUnpinnedItems && pinnedLabel.isNotBlank()
    val dateProbeItems = if (usePinnedBucket) items.filterNot { it.isPinned } else items

    val adaptiveDateState = when (mode.sortBy) {
        BookshelfSortBy.DateAdded -> resolveAdaptiveEpochDateState(
            items = dateProbeItems,
            epochMillisOfBook = { it.createdAt },
            yearMonthFormatter = yearMonthFormatter,
            monthDayFormatter = monthDayFormatter,
            zoneId = zoneId,
        )
        BookshelfSortBy.LastRead -> resolveAdaptiveEpochDateState(
            items = dateProbeItems,
            epochMillisOfBook = { it.lastReadAt },
            yearMonthFormatter = yearMonthFormatter,
            monthDayFormatter = monthDayFormatter,
            zoneId = zoneId,
        )
        else -> null
    }
    if (adaptiveDateState == AdaptiveEpochDateState.AllSameDay) {
        return if (usePinnedBucket) {
            List(items.size) { index ->
                if (items[index].isPinned) pinnedLabel else "${index + 1} / ${items.size}"
            }
        } else {
            buildPositionFallbackLabels(items.size)
        }
    }
    val epochDateFormatter = (adaptiveDateState as? AdaptiveEpochDateState.UseFormatter)?.formatter
        ?: yearMonthFormatter
    val effectiveSortBy = if (adaptiveDateState == AdaptiveEpochDateState.AllMissing) {
        BookshelfSortBy.Title
    } else {
        mode.sortBy
    }

    val labels = mapSortedDisplayItemLabels(
        items = items,
        usePinnedBucket = usePinnedBucket,
        pinnedLabel = pinnedLabel,
        sortBy = effectiveSortBy,
        readingProgressByBookId = readingProgressByBookId,
        indexLocale = indexLocale,
        bucketResolver = bucketResolver,
        epochDateFormatter = epochDateFormatter,
        ungroupedLabelResolver = ungroupedLabelResolver,
        ungroupedPrefixForSingleBook = ungroupedPrefix,
        zoneId = zoneId,
    )
    if (items.size <= 1 || !hasSingleDistinctLabel(labels)) {
        return labels
    }

    // 主排序维度全页落入同一桶时，若次级排序已按 Title 排好，优先降级到 Title 索引。
    if (effectiveSortBy != BookshelfSortBy.Title &&
        effectiveSortBy != BookshelfSortBy.FileName &&
        effectiveSortBy != BookshelfSortBy.DateAdded
    ) {
        val titleFallbackLabels = mapSortedDisplayItemLabels(
            items = items,
            usePinnedBucket = usePinnedBucket,
            pinnedLabel = pinnedLabel,
            sortBy = BookshelfSortBy.Title,
            readingProgressByBookId = readingProgressByBookId,
            indexLocale = indexLocale,
            bucketResolver = bucketResolver,
            epochDateFormatter = epochDateFormatter,
            ungroupedLabelResolver = ungroupedLabelResolver,
            ungroupedPrefixForSingleBook = ungroupedPrefix,
            zoneId = zoneId,
        )
        if (!hasSingleDistinctLabel(titleFallbackLabels)) {
            return titleFallbackLabels
        }
    }
    return buildPositionFallbackLabels(items.size)
}

private fun mapSortedDisplayItemLabels(
    items: List<BookshelfDisplayItem>,
    usePinnedBucket: Boolean,
    pinnedLabel: String,
    sortBy: BookshelfSortBy,
    readingProgressByBookId: Map<Long, Float>,
    indexLocale: BookshelfIndexLocale,
    bucketResolver: BookshelfTextBucketResolver,
    epochDateFormatter: DateTimeFormatter,
    ungroupedLabelResolver: (BookshelfGroupBy) -> String,
    ungroupedPrefixForSingleBook: String?,
    zoneId: ZoneId,
): List<String> = List(items.size) { index ->
    val item = items[index]
    if (usePinnedBucket && item.isPinned) {
        pinnedLabel
    } else {
        resolveSortedDisplayItemLabel(
            item = item,
            sortBy = sortBy,
            readingProgressByBookId = readingProgressByBookId,
            indexLocale = indexLocale,
            bucketResolver = bucketResolver,
            epochDateFormatter = epochDateFormatter,
            ungroupedLabelResolver = ungroupedLabelResolver,
            ungroupedPrefixForSingleBook = ungroupedPrefixForSingleBook,
            zoneId = zoneId,
        )
    }
}

private sealed interface AdaptiveEpochDateState {
    data class UseFormatter(val formatter: DateTimeFormatter) : AdaptiveEpochDateState
    data object AllSameDay : AdaptiveEpochDateState
    data object AllMissing : AdaptiveEpochDateState
}

private fun buildPositionFallbackLabels(total: Int): List<String> =
    List(total) { index -> "${index + 1} / $total" }

private fun hasSingleDistinctLabel(labels: List<String>): Boolean {
    if (labels.size <= 1) return true
    val first = labels[0]
    for (i in 1 until labels.size) {
        if (labels[i] != first) return false
    }
    return true
}

/**
 * 时间戳自适应粒度：跨月用年月、同月跨天用月日、全在同一天退化为位置序号、全缺失则回落到 `Title` 索引。
 */
private fun resolveAdaptiveEpochDateState(
    items: List<BookshelfDisplayItem>,
    epochMillisOfBook: (com.dollchestra.aperire.domain.book.Book) -> Long,
    yearMonthFormatter: DateTimeFormatter,
    monthDayFormatter: DateTimeFormatter,
    zoneId: ZoneId,
): AdaptiveEpochDateState {
    val distinctMonths = HashSet<YearMonth>(2)
    val distinctDays = HashSet<LocalDate>(2)
    var hasValidDate = false
    for (item in items) {
        val epochMillis = when (item) {
            is BookshelfDisplayItem.SingleBook -> epochMillisOfBook(item.book)
            is BookshelfDisplayItem.Group -> item.group.books.maxOfOrNull(epochMillisOfBook) ?: 0L
            is BookshelfDisplayItem.SectionHeader -> 0L
        }
        if (epochMillis <= 0L) continue
        hasValidDate = true
        val zonedDate = Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate()
        distinctMonths.add(YearMonth.from(zonedDate))
        if (distinctMonths.size >= 2) return AdaptiveEpochDateState.UseFormatter(yearMonthFormatter)
        distinctDays.add(zonedDate)
    }
    return when {
        !hasValidDate -> AdaptiveEpochDateState.AllMissing
        distinctDays.size >= 2 -> AdaptiveEpochDateState.UseFormatter(monthDayFormatter)
        else -> AdaptiveEpochDateState.AllSameDay
    }
}

private fun resolveSortedDisplayItemLabel(
    item: BookshelfDisplayItem,
    sortBy: BookshelfSortBy,
    readingProgressByBookId: Map<Long, Float>,
    indexLocale: BookshelfIndexLocale,
    bucketResolver: BookshelfTextBucketResolver,
    epochDateFormatter: DateTimeFormatter,
    ungroupedLabelResolver: (BookshelfGroupBy) -> String,
    ungroupedPrefixForSingleBook: String?,
    zoneId: ZoneId,
): String = when (item) {
    is BookshelfDisplayItem.SectionHeader -> item.title ?: ungroupedLabelResolver(item.subGroupType)
    is BookshelfDisplayItem.SingleBook -> {
        val base = resolveSingleBookLabel(
            item = item,
            sortBy = sortBy,
            readingProgressByBookId = readingProgressByBookId,
            indexLocale = indexLocale,
            bucketResolver = bucketResolver,
            epochDateFormatter = epochDateFormatter,
            zoneId = zoneId,
        )
        if (ungroupedPrefixForSingleBook == null || base.isBlank()) {
            base
        } else {
            "$ungroupedPrefixForSingleBook · $base"
        }
    }
    is BookshelfDisplayItem.Group ->
        resolveGroupLabel(
            item = item,
            sortBy = sortBy,
            readingProgressByBookId = readingProgressByBookId,
            indexLocale = indexLocale,
            bucketResolver = bucketResolver,
            epochDateFormatter = epochDateFormatter,
            zoneId = zoneId,
        )
}

private fun resolveTitleFallbackBucket(
    item: BookshelfDisplayItem,
    indexLocale: BookshelfIndexLocale,
    bucketResolver: BookshelfTextBucketResolver,
    ungroupedLabelResolver: (BookshelfGroupBy) -> String,
): String = when (item) {
    is BookshelfDisplayItem.SingleBook ->
        extractTextIndexBucket(resolveBookSortText(item.book, BookshelfSortBy.Title, indexLocale), indexLocale, bucketResolver)
    is BookshelfDisplayItem.Group ->
        extractTextIndexBucket(item.group.name, indexLocale, bucketResolver)
    is BookshelfDisplayItem.SectionHeader ->
        item.title ?: ungroupedLabelResolver(item.subGroupType)
}

private fun resolveSingleBookLabel(
    item: BookshelfDisplayItem.SingleBook,
    sortBy: BookshelfSortBy,
    readingProgressByBookId: Map<Long, Float>,
    indexLocale: BookshelfIndexLocale,
    bucketResolver: BookshelfTextBucketResolver,
    epochDateFormatter: DateTimeFormatter,
    zoneId: ZoneId,
): String {
    val book = item.book
    val titleFallback: () -> String = {
        extractTextIndexBucket(resolveBookSortText(book, BookshelfSortBy.Title, indexLocale), indexLocale, bucketResolver)
    }
    return when (sortBy) {
        BookshelfSortBy.Title -> titleFallback()
        BookshelfSortBy.FileName, BookshelfSortBy.Author, BookshelfSortBy.Series -> {
            val primaryText = resolveBookSortText(book, sortBy, indexLocale)
            if (primaryText.isNotBlank()) {
                extractTextIndexBucket(primaryText, indexLocale, bucketResolver)
            } else {
                titleFallback()
            }
        }
        BookshelfSortBy.DateAdded -> {
            if (book.createdAt > 0L) {
                epochDateFormatter.format(Instant.ofEpochMilli(book.createdAt).atZone(zoneId))
            } else {
                titleFallback()
            }
        }
        BookshelfSortBy.PublishDate -> {
            parsePublishDateSortKey(book.publishDate)?.formatBucketLabel() ?: titleFallback()
        }
        BookshelfSortBy.LastRead -> {
            if (book.lastReadAt > 0L) {
                epochDateFormatter.format(Instant.ofEpochMilli(book.lastReadAt).atZone(zoneId))
            } else {
                MISSING_DATE_BUCKET
            }
        }
        BookshelfSortBy.ReadingProgress -> formatProgressBucketLabel(readingProgressByBookId[book.id] ?: 0f)
        BookshelfSortBy.WordCount -> formatWordCountBucketLabel(book.wordCount)
        BookshelfSortBy.FileSize -> formatFileSizeBucketLabel(book.fileSize)
    }
}

private fun resolveGroupLabel(
    item: BookshelfDisplayItem.Group,
    sortBy: BookshelfSortBy,
    readingProgressByBookId: Map<Long, Float>,
    indexLocale: BookshelfIndexLocale,
    bucketResolver: BookshelfTextBucketResolver,
    epochDateFormatter: DateTimeFormatter,
    zoneId: ZoneId,
): String {
    val group = item.group
    val titleFallback: () -> String = {
        extractTextIndexBucket(group.name, indexLocale, bucketResolver)
    }
    return when (sortBy) {
        BookshelfSortBy.Title, BookshelfSortBy.FileName -> titleFallback()
        BookshelfSortBy.Author, BookshelfSortBy.Series -> {
            val primaryText = resolveGroupSortText(group, sortBy, indexLocale)
            if (primaryText.isNotBlank()) {
                extractTextIndexBucket(primaryText, indexLocale, bucketResolver)
            } else {
                titleFallback()
            }
        }
        BookshelfSortBy.DateAdded -> {
            val latest = group.books.maxOfOrNull { it.createdAt } ?: 0L
            if (latest > 0L) {
                epochDateFormatter.format(Instant.ofEpochMilli(latest).atZone(zoneId))
            } else {
                titleFallback()
            }
        }
        BookshelfSortBy.PublishDate -> {
            val latest = group.books.mapNotNull { parsePublishDateSortKey(it.publishDate) }.maxOrNull()
            latest?.formatBucketLabel() ?: titleFallback()
        }
        BookshelfSortBy.LastRead -> {
            val latest = group.books.maxOfOrNull { it.lastReadAt } ?: 0L
            if (latest > 0L) {
                epochDateFormatter.format(Instant.ofEpochMilli(latest).atZone(zoneId))
            } else {
                MISSING_DATE_BUCKET
            }
        }
        BookshelfSortBy.ReadingProgress ->
            formatProgressBucketLabel(groupAverageReadingProgress(group.books, readingProgressByBookId))
        BookshelfSortBy.WordCount -> formatWordCountBucketLabel(groupTotalWordCount(group.books))
        BookshelfSortBy.FileSize -> formatFileSizeBucketLabel(groupTotalFileSize(group.books))
    }
}

private fun formatProgressBucketLabel(progress: Float): String {
    val clampedPercent = ((progress.takeIf { it.isFinite() } ?: 0f).coerceIn(0f, 1f) * 100f).toInt()
    val bucket = (clampedPercent / 10) * 10
    return "$bucket%"
}

internal fun formatWordCountBucketLabel(wordCount: Long): String {
    if (wordCount <= 0L) return MISSING_DATE_BUCKET
    return when {
        wordCount >= 1_000_000L -> "${wordCount / 1_000_000L}M"
        wordCount >= 100_000L -> "${(wordCount / 100_000L) * 100}k"
        wordCount >= 10_000L -> "${(wordCount / 10_000L) * 10}k"
        wordCount >= 1_000L -> "${wordCount / 1_000L}k"
        else -> "<1k"
    }
}

internal fun formatFileSizeBucketLabel(fileSizeBytes: Long): String {
    if (fileSizeBytes <= 0L) return MISSING_DATE_BUCKET
    val kb = 1024L
    val mb = kb * 1024L
    val gb = mb * 1024L
    return when {
        fileSizeBytes >= gb -> "${fileSizeBytes / gb} GB"
        fileSizeBytes >= 100L * mb -> "${(fileSizeBytes / (100L * mb)) * 100} MB"
        fileSizeBytes >= 10L * mb -> "${(fileSizeBytes / (10L * mb)) * 10} MB"
        fileSizeBytes >= mb -> "${fileSizeBytes / mb} MB"
        fileSizeBytes >= 100L * kb -> "${(fileSizeBytes / (100L * kb)) * 100} KB"
        else -> "<100 KB"
    }
}

private fun formatSeriesVolumeLabel(position: Float?): String? {
    if (position == null || !position.isFinite()) return null
    val whole = position.toInt()
    return if (position == whole.toFloat()) {
        "#$whole"
    } else {
        "#${BigDecimal.valueOf(position.toDouble()).stripTrailingZeros().toPlainString()}"
    }
}

@Composable
internal fun rememberBookshelfFastScrollLabels(
    items: List<BookshelfDisplayItem>,
    mode: BookshelfFastScrollMode,
    readingProgressByBookId: Map<Long, Float> = emptyMap(),
    enabled: Boolean = true,
): List<String> {
    if (!enabled || items.isEmpty()) return emptyList()
    val indexLocale = resolveBookshelfIndexLocale(currentJavaLocale)
    val bucketResolver = androidBookshelfTextBucketResolver(indexLocale)
    val yearMonthFormatter = rememberDateFormatter(DATE_SKELETON_YEAR_MONTH)
    val monthDayFormatter = rememberDateFormatter(DATE_SKELETON_MONTH_DAY)
    val ungroupedAuthor = stringResource(BookshelfGroupBy.Author.ungroupedSectionLabelRes)
    val ungroupedSeries = stringResource(BookshelfGroupBy.Series.ungroupedSectionLabelRes)
    val ungroupedSubject = stringResource(BookshelfGroupBy.Subject.ungroupedSectionLabelRes)
    val ungroupedDirectory = stringResource(BookshelfGroupBy.Directory.ungroupedSectionLabelRes)
    val ungroupedOrigin = stringResource(BookshelfGroupBy.Origin.ungroupedSectionLabelRes)
    val ungroupedDefault = stringResource(BookshelfGroupBy.None.ungroupedSectionLabelRes)
    val pinnedLabel = stringResource(R.string.bookshelf_fast_scroll_pinned)
    val effectiveProgressMap = if (mode is BookshelfFastScrollMode.Sorted && mode.sortBy == BookshelfSortBy.ReadingProgress) {
        readingProgressByBookId
    } else {
        emptyMap()
    }

    return remember(
        items,
        mode,
        effectiveProgressMap,
        indexLocale,
        bucketResolver,
        yearMonthFormatter,
        monthDayFormatter,
        ungroupedAuthor,
        ungroupedSeries,
        ungroupedSubject,
        ungroupedDirectory,
        ungroupedOrigin,
        ungroupedDefault,
        pinnedLabel,
    ) {
        buildBookshelfFastScrollLabels(
            items = items,
            mode = mode,
            yearMonthFormatter = yearMonthFormatter,
            monthDayFormatter = monthDayFormatter,
            readingProgressByBookId = effectiveProgressMap,
            indexLocale = indexLocale,
            bucketResolver = bucketResolver,
            pinnedLabel = pinnedLabel,
            ungroupedLabelResolver = { type ->
                when (type) {
                    BookshelfGroupBy.Author -> ungroupedAuthor
                    BookshelfGroupBy.Series -> ungroupedSeries
                    BookshelfGroupBy.Subject -> ungroupedSubject
                    BookshelfGroupBy.Directory -> ungroupedDirectory
                    BookshelfGroupBy.Origin -> ungroupedOrigin
                    BookshelfGroupBy.CoverHue,
                    BookshelfGroupBy.None -> ungroupedDefault
                }
            },
        )
    }
}
