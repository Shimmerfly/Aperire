package com.dollchestra.aperire.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookshelfIndexLocale
import com.dollchestra.aperire.domain.library.BookshelfTextBucketResolver
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.resolveBookshelfIndexLocale
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.ui.components.currentJavaLocale
import com.dollchestra.aperire.ui.components.rememberDateFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val SIZE_TIER_500_KB = 500L * 1024L
private const val SIZE_TIER_1_MB = 1024L * 1024L
private const val SIZE_TIER_5_MB = 5L * 1024L * 1024L
private const val SIZE_TIER_20_MB = 20L * 1024L * 1024L
private const val SIZE_TIER_100_MB = 100L * 1024L * 1024L

private const val MANUAL_SECTION_KEY = "_manual"
private const val ROOT_SECTION_KEY = "/"

@Immutable
internal sealed interface ImportDisplayRow {
    val key: String
    val contentType: String

    @Immutable
    data class FolderHeader(
        val sectionKey: String,
        val headerDisplay: ImportFolderHeaderDisplay,
        val totalBookCount: Int,
        val selectableUris: Set<String>,
        val serviceType: CloudServiceType?,
        val isAllImported: Boolean,
        val isExpanded: Boolean,
        val addBottomGap: Boolean,
    ) : ImportDisplayRow {
        val displayTitle: String get() = headerDisplay.title
        override val key: String get() = "hdr_$sectionKey"
        override val contentType: String get() = "import_group_header"
    }

    @Immutable
    data class BookItem(
        val sectionKey: String?,
        val sectionTitle: String?,
        val book: ImportCandidateBook,
        val shapeIndex: Int,
        val shapeCount: Int,
        val addBottomGap: Boolean,
    ) : ImportDisplayRow {
        override val key: String
            get() = if (sectionKey != null) "${sectionKey}_${book.uriString}" else book.uriString
        override val contentType: String get() = "import_candidate_book"
    }
}

private data class DirectorySectionSpec(
    val sectionKey: String,
    val folderName: String,
    val books: List<ImportCandidateBook>,
    val selectableUris: Set<String>,
    val serviceType: CloudServiceType?,
    val statusTier: Int,
    val isAllImported: Boolean,
)

internal fun buildImportDisplayRows(
    layout: ImportListLayout,
    groupExpandOverrides: Map<String, Boolean> = emptyMap(),
    manualGroupLabel: String,
    driveRootLabel: String = "",
): List<ImportDisplayRow> {
    val rows = ArrayList<ImportDisplayRow>()

    fun appendFolderSection(
        sectionKey: String,
        folderName: String,
        books: List<ImportCandidateBook>,
        selectableUris: Set<String>,
        isFilePath: Boolean,
        serviceType: CloudServiceType?,
        isAllImported: Boolean,
        defaultExpanded: Boolean,
        addSectionBottomGap: Boolean,
    ) {
        val isExpanded = groupExpandOverrides[sectionKey] ?: defaultExpanded
        val headerDisplay = resolveImportFolderHeaderDisplay(
            rawPath = folderName,
            isFilePath = isFilePath,
            serviceType = serviceType,
            currentDriveRootLabel = driveRootLabel,
        )
        rows.add(
            ImportDisplayRow.FolderHeader(
                sectionKey = sectionKey,
                headerDisplay = headerDisplay,
                totalBookCount = books.size,
                selectableUris = selectableUris,
                serviceType = serviceType,
                isAllImported = isAllImported,
                isExpanded = isExpanded,
                addBottomGap = !isExpanded && addSectionBottomGap,
            )
        )
        if (isExpanded) {
            val totalSectionCount = 1 + books.size
            books.forEachIndexed { subIndex, book ->
                val isLast = subIndex == books.lastIndex
                rows.add(
                    ImportDisplayRow.BookItem(
                        sectionKey = sectionKey,
                        sectionTitle = headerDisplay.title,
                        book = book,
                        shapeIndex = subIndex + 1,
                        shapeCount = totalSectionCount,
                        addBottomGap = isLast && addSectionBottomGap,
                    )
                )
            }
        }
    }

    when (layout) {
        is ImportListLayout.Grouped -> {
            val hasStandaloneSection = layout.standaloneBooks.isNotEmpty()
            val hasFolderGroups = layout.groups.isNotEmpty()

            if (layout.manualBooks.isNotEmpty()) {
                appendFolderSection(
                    sectionKey = MANUAL_SECTION_KEY,
                    folderName = manualGroupLabel,
                    books = layout.manualBooks,
                    selectableUris = layout.manualSelectableUris,
                    isFilePath = false,
                    serviceType = null,
                    isAllImported = isImportGroupAllImported(layout.manualBooks),
                    defaultExpanded = true,
                    addSectionBottomGap = hasStandaloneSection || hasFolderGroups,
                )
            }

            if (hasStandaloneSection && !hasFolderGroups) {
                layout.standaloneBooks.forEachIndexed { index, book ->
                    rows.add(
                        ImportDisplayRow.BookItem(
                            sectionKey = null,
                            sectionTitle = null,
                            book = book,
                            shapeIndex = index,
                            shapeCount = layout.standaloneBooks.size,
                            addBottomGap = false,
                        )
                    )
                }
            } else if (hasFolderGroups) {
                val directorySections = ArrayList<DirectorySectionSpec>(
                    layout.groups.size + if (hasStandaloneSection) 1 else 0
                )
                if (hasStandaloneSection) {
                    directorySections.add(
                        DirectorySectionSpec(
                            sectionKey = ROOT_SECTION_KEY,
                            folderName = ROOT_SECTION_KEY,
                            books = layout.standaloneBooks,
                            selectableUris = layout.standaloneSelectableUris,
                            serviceType = null,
                            statusTier = importGroupStatusTier(layout.standaloneBooks),
                            isAllImported = isImportGroupAllImported(layout.standaloneBooks),
                        )
                    )
                }
                for (group in layout.groups) {
                    val sectionKey = group.serviceType?.let { "${it.name}:${group.directoryName}" } ?: group.directoryName
                    directorySections.add(
                        DirectorySectionSpec(
                            sectionKey = sectionKey,
                            folderName = group.directoryName,
                            books = group.books,
                            selectableUris = group.selectableUris,
                            serviceType = group.serviceType,
                            statusTier = importGroupStatusTier(group.books),
                            isAllImported = isImportGroupAllImported(group.books),
                        )
                    )
                }
                directorySections.sortBy { it.statusTier }
                directorySections.forEachIndexed { idx, section ->
                    appendFolderSection(
                        sectionKey = section.sectionKey,
                        folderName = section.folderName,
                        books = section.books,
                        selectableUris = section.selectableUris,
                        isFilePath = true,
                        serviceType = section.serviceType,
                        isAllImported = section.isAllImported,
                        defaultExpanded = !section.isAllImported,
                        addSectionBottomGap = idx != directorySections.lastIndex,
                    )
                }
            }
        }
        is ImportListLayout.Flat -> {
            layout.books.forEachIndexed { index, book ->
                rows.add(
                    ImportDisplayRow.BookItem(
                        sectionKey = null,
                        sectionTitle = null,
                        book = book,
                        shapeIndex = index,
                        shapeCount = layout.books.size,
                        addBottomGap = false,
                    )
                )
            }
        }
    }
    return rows
}

internal fun formatImportFileSizeBucket(bytes: Long): String = when {
    bytes < SIZE_TIER_500_KB -> "< 500 KB"
    bytes < SIZE_TIER_1_MB -> "500 KB–1 MB"
    bytes < SIZE_TIER_5_MB -> "1–5 MB"
    bytes < SIZE_TIER_20_MB -> "5–20 MB"
    bytes < SIZE_TIER_100_MB -> "20–100 MB"
    else -> "100 MB+"
}

internal fun buildImportFastScrollLabels(
    rows: List<ImportDisplayRow>,
    sortBy: ImportSortBy,
    importedBucketLabel: String,
    yearMonthFormatter: DateTimeFormatter,
    monthDayFormatter: DateTimeFormatter = yearMonthFormatter,
    indexLocale: BookshelfIndexLocale = BookshelfIndexLocale.Pinyin,
    bucketResolver: BookshelfTextBucketResolver = androidBookshelfTextBucketResolver(indexLocale),
    zoneId: ZoneId = ZoneId.systemDefault(),
): List<String> {
    if (rows.isEmpty()) return emptyList()

    val headerCount = rows.count { it is ImportDisplayRow.FolderHeader }
    val hasUnheadedStandalone = rows.any { it is ImportDisplayRow.BookItem && it.sectionKey == null }
    val distinctSectionCount = headerCount + if (headerCount > 0 && hasUnheadedStandalone) 1 else 0

    if (distinctSectionCount >= 2) {
        return List(rows.size) { index ->
            when (val row = rows[index]) {
                is ImportDisplayRow.FolderHeader -> row.displayTitle
                is ImportDisplayRow.BookItem -> row.sectionTitle ?: ROOT_SECTION_KEY
            }
        }
    }

    val bookRowIndices = ArrayList<Int>(rows.size)
    val books = ArrayList<ImportCandidateBook>(rows.size)
    for (i in rows.indices) {
        val row = rows[i]
        if (row is ImportDisplayRow.BookItem) {
            bookRowIndices.add(i)
            books.add(row.book)
        }
    }
    if (books.isEmpty()) {
        return rows.map { row ->
            when (row) {
                is ImportDisplayRow.FolderHeader -> row.displayTitle
                is ImportDisplayRow.BookItem -> row.sectionTitle ?: ""
            }
        }
    }

    val hasUnimported = books.any { !it.isAlreadyInBookshelf }
    val hasImported = books.any { it.isAlreadyInBookshelf }
    val splitImportedBucket = hasUnimported && hasImported

    val bookLabels: List<String> = if (splitImportedBucket) {
        val activeBooks = books.filter { !it.isAlreadyInBookshelf }
        val activeLabels = buildImportBookBucketLabels(
            books = activeBooks,
            sortBy = sortBy,
            yearMonthFormatter = yearMonthFormatter,
            monthDayFormatter = monthDayFormatter,
            indexLocale = indexLocale,
            bucketResolver = bucketResolver,
            zoneId = zoneId,
        )
        var activeCursor = 0
        List(books.size) { idx ->
            if (books[idx].isAlreadyInBookshelf) {
                importedBucketLabel
            } else {
                activeLabels[activeCursor++]
            }
        }
    } else {
        buildImportBookBucketLabels(
            books = books,
            sortBy = sortBy,
            yearMonthFormatter = yearMonthFormatter,
            monthDayFormatter = monthDayFormatter,
            indexLocale = indexLocale,
            bucketResolver = bucketResolver,
            zoneId = zoneId,
        )
    }

    val firstBookLabel = bookLabels.first()
    val result = MutableList(rows.size) { firstBookLabel }
    for (i in bookRowIndices.indices) {
        result[bookRowIndices[i]] = bookLabels[i]
    }
    return result
}

private fun buildImportBookBucketLabels(
    books: List<ImportCandidateBook>,
    sortBy: ImportSortBy,
    yearMonthFormatter: DateTimeFormatter,
    monthDayFormatter: DateTimeFormatter,
    indexLocale: BookshelfIndexLocale,
    bucketResolver: BookshelfTextBucketResolver,
    zoneId: ZoneId,
): List<String> {
    if (books.isEmpty()) return emptyList()
    return when (sortBy) {
        ImportSortBy.Name -> buildNameBucketLabels(books, indexLocale, bucketResolver)
        ImportSortBy.Date -> buildDateBucketLabels(
            books = books,
            yearMonthFormatter = yearMonthFormatter,
            monthDayFormatter = monthDayFormatter,
            indexLocale = indexLocale,
            bucketResolver = bucketResolver,
            zoneId = zoneId,
        )
        ImportSortBy.Size -> buildSizeBucketLabels(books)
    }
}

private fun buildNameBucketLabels(
    books: List<ImportCandidateBook>,
    indexLocale: BookshelfIndexLocale,
    bucketResolver: BookshelfTextBucketResolver,
): List<String> {
    val labels = List(books.size) { idx ->
        extractTextIndexBucket(books[idx].sortTitleText(), indexLocale, bucketResolver)
    }
    return if (books.size > 1 && hasSingleDistinctLabel(labels)) {
        buildImportPositionLabels(books.size)
    } else {
        labels
    }
}

private sealed interface ImportDateGranularity {
    data class UseFormatter(val formatter: DateTimeFormatter) : ImportDateGranularity
    data object AllSameDay : ImportDateGranularity
    data object AllMissing : ImportDateGranularity
}

private fun buildDateBucketLabels(
    books: List<ImportCandidateBook>,
    yearMonthFormatter: DateTimeFormatter,
    monthDayFormatter: DateTimeFormatter,
    indexLocale: BookshelfIndexLocale,
    bucketResolver: BookshelfTextBucketResolver,
    zoneId: ZoneId,
): List<String> {
    val distinctMonths = HashSet<YearMonth>(2)
    val distinctDays = HashSet<LocalDate>(2)
    var hasValidDate = false
    var hasMissingDate = false
    for (book in books) {
        if (book.lastModified <= 0L) {
            hasMissingDate = true
        } else {
            hasValidDate = true
            val date = Instant.ofEpochMilli(book.lastModified).atZone(zoneId).toLocalDate()
            distinctMonths.add(YearMonth.from(date))
            if (distinctMonths.size >= 2) break
            distinctDays.add(date)
        }
    }
    val granularity = when {
        !hasValidDate -> ImportDateGranularity.AllMissing
        distinctMonths.size >= 2 -> ImportDateGranularity.UseFormatter(yearMonthFormatter)
        distinctDays.size >= 2 || hasMissingDate -> ImportDateGranularity.UseFormatter(monthDayFormatter)
        else -> ImportDateGranularity.AllSameDay
    }
    return when (granularity) {
        ImportDateGranularity.AllMissing -> buildNameBucketLabels(books, indexLocale, bucketResolver)
        ImportDateGranularity.AllSameDay -> buildImportPositionLabels(books.size)
        is ImportDateGranularity.UseFormatter -> List(books.size) { idx ->
            val epochMillis = books[idx].lastModified
            if (epochMillis > 0L) {
                granularity.formatter.format(Instant.ofEpochMilli(epochMillis).atZone(zoneId))
            } else {
                MISSING_DATE_BUCKET
            }
        }
    }
}

private fun buildSizeBucketLabels(books: List<ImportCandidateBook>): List<String> {
    val tierLabels = List(books.size) { idx -> formatImportFileSizeBucket(books[idx].size) }
    if (books.size <= 1 || !hasSingleDistinctLabel(tierLabels)) {
        return tierLabels
    }
    val exactLabels = List(books.size) { idx -> books[idx].formattedSize }
    return if (hasSingleDistinctLabel(exactLabels)) {
        buildImportPositionLabels(books.size)
    } else {
        exactLabels
    }
}

private fun buildImportPositionLabels(total: Int): List<String> =
    List(total) { index -> "${index + 1} / $total" }

private fun hasSingleDistinctLabel(labels: List<String>): Boolean {
    if (labels.size <= 1) return true
    val first = labels[0]
    for (i in 1 until labels.size) {
        if (labels[i] != first) return false
    }
    return true
}

@Composable
internal fun rememberImportFastScrollLabels(
    rows: List<ImportDisplayRow>,
    sortBy: ImportSortBy,
): List<String> {
    val indexLocale = resolveBookshelfIndexLocale(currentJavaLocale)
    val bucketResolver = androidBookshelfTextBucketResolver(indexLocale)
    val yearMonthFormatter = rememberDateFormatter(DATE_SKELETON_YEAR_MONTH)
    val monthDayFormatter = rememberDateFormatter(DATE_SKELETON_MONTH_DAY)
    val importedBucketLabel = stringResource(R.string.transfers_status_imported)

    return remember(
        rows,
        sortBy,
        importedBucketLabel,
        indexLocale,
        bucketResolver,
        yearMonthFormatter,
        monthDayFormatter,
    ) {
        buildImportFastScrollLabels(
            rows = rows,
            sortBy = sortBy,
            importedBucketLabel = importedBucketLabel,
            yearMonthFormatter = yearMonthFormatter,
            monthDayFormatter = monthDayFormatter,
            indexLocale = indexLocale,
            bucketResolver = bucketResolver,
        )
    }
}
