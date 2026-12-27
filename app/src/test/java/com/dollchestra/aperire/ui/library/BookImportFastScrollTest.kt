package com.dollchestra.aperire.ui.library

import com.dollchestra.aperire.domain.library.BookshelfIndexLocale
import com.dollchestra.aperire.domain.library.TransferStatus
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import com.dollchestra.aperire.domain.system.CloudServiceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class BookImportFastScrollTest {

    private val ymFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)
    private val mdFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd", Locale.US)

    private fun book(
        id: String,
        name: String,
        size: Long = 2L * 1024L * 1024L,
        lastModified: Long = 0L,
        imported: Boolean = false,
        transferStatus: TransferStatus? = null,
    ): ImportCandidateBook = ImportCandidateBook(
        uriString = "file:///$id",
        name = name,
        size = size,
        isAlreadyInBookshelf = imported,
        lastModified = lastModified,
        transferStatus = transferStatus,
    )

    @Test
    fun candidateComparator_nameSortFollowsPinyinBucketsAndPreservesStatusTiers() {
        val resolver = androidBookshelfTextBucketResolver(BookshelfIndexLocale.Pinyin)
        val books = listOf(
            book("1", "《三体》.epub"),
            book("2", "追风筝的人.epub"),
            book("3", "百年孤独.epub"),
            book("4", "Alpha.epub"),
            book("5", "1984.epub"),
            book("6", "已入库.epub", imported = true),
            book("7", "下载中.epub", transferStatus = TransferStatus.Downloading),
        )

        val asc = books.sortedWith(
            buildImportCandidateComparator(
                sortBy = ImportSortBy.Name,
                sortOrder = ImportSortOrder.Ascending,
                indexLocale = BookshelfIndexLocale.Pinyin,
                bucketResolver = resolver,
            )
        )

        assertEquals(
            listOf("Alpha.epub", "百年孤独.epub", "《三体》.epub", "追风筝的人.epub", "1984.epub", "下载中.epub", "已入库.epub"),
            asc.map { it.name },
        )
        assertEquals(
            asc.map { it.name },
            sortImportCandidates(
                books = books,
                sortBy = ImportSortBy.Name,
                sortOrder = ImportSortOrder.Ascending,
                indexLocale = BookshelfIndexLocale.Pinyin,
                bucketResolver = resolver,
            ).map { it.name },
        )

        val activeBuckets = asc.take(5).map { resolver.resolveBucket(it.sortTitleText()) }
        for (i in 1 until activeBuckets.size) {
            assertTrue(
                "Expected monotonic buckets at $i: ${activeBuckets.map { it.label }}",
                activeBuckets[i].order >= activeBuckets[i - 1].order,
            )
        }
    }

    @Test
    fun candidateComparator_dateSortKeepsMissingDatesLastInBothDirections() {
        val older = Instant.parse("2026-09-01T00:00:00Z").toEpochMilli()
        val newer = Instant.parse("2026-11-01T00:00:00Z").toEpochMilli()
        val items = listOf(
            book("missing", "无时间.epub", lastModified = 0L),
            book("newer", "新书.epub", lastModified = newer),
            book("older", "旧书.epub", lastModified = older),
        )

        val asc = items.sortedWith(buildImportCandidateComparator(ImportSortBy.Date, ImportSortOrder.Ascending))
        val desc = items.sortedWith(buildImportCandidateComparator(ImportSortBy.Date, ImportSortOrder.Descending))

        assertEquals(listOf("旧书.epub", "新书.epub", "无时间.epub"), asc.map { it.name })
        assertEquals(listOf("新书.epub", "旧书.epub", "无时间.epub"), desc.map { it.name })
    }

    @Test
    fun displayRowsAndLabels_multiFolderGroupedShowsFolderShortNamesAndTracksCollapse() {
        val groupA = ImportCandidateGroup(
            directoryName = "Books/2026/轻小说",
            books = listOf(book("a1", "Alpha.epub"), book("a2", "Beta.epub")),
        )
        val groupB = ImportCandidateGroup(
            directoryName = "My Drive/科幻",
            books = listOf(book("b1", "三体.epub")),
            serviceType = CloudServiceType.GoogleDrive,
        )
        val layout = ImportListLayout.Grouped(
            manualBooks = listOf(book("m1", "手动.epub")),
            groups = listOf(groupA, groupB),
        )

        val expandedRows = buildImportDisplayRows(
            layout = layout,
            groupExpandOverrides = emptyMap(),
            manualGroupLabel = "手动选择",
            driveRootLabel = "My Drive",
        )
        assertEquals(7, expandedRows.size)
        assertEquals(
            listOf("手动选择", "手动选择", "轻小说", "轻小说", "轻小说", "科幻", "科幻"),
            buildImportFastScrollLabels(
                rows = expandedRows,
                sortBy = ImportSortBy.Name,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )

        val collapsedRows = buildImportDisplayRows(
            layout = layout,
            groupExpandOverrides = mapOf("Books/2026/轻小说" to false),
            manualGroupLabel = "手动选择",
            driveRootLabel = "My Drive",
        )
        assertEquals(5, collapsedRows.size)
        assertEquals(
            listOf("手动选择", "手动选择", "轻小说", "科幻", "科幻"),
            buildImportFastScrollLabels(
                rows = collapsedRows,
                sortBy = ImportSortBy.Name,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun fastScrollLabels_singleFolderDegradesToSortBucketsAndMergesImportedTail() {
        val group = ImportCandidateGroup(
            directoryName = "Books/轻小说",
            books = listOf(
                book("1", "百年孤独.epub"),
                book("2", "《三体》.epub"),
                book("3", "已导入A.epub", imported = true),
                book("4", "已导入Z.epub", imported = true),
            ),
        )
        val rows = buildImportDisplayRows(
            layout = ImportListLayout.Grouped(groups = listOf(group)),
            groupExpandOverrides = emptyMap(),
            manualGroupLabel = "手动选择",
        )

        assertEquals(
            listOf("B", "B", "S", "已导入", "已导入"),
            buildImportFastScrollLabels(
                rows = rows,
                sortBy = ImportSortBy.Name,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun fastScrollLabels_allImportedBooksStillIndexBySortDimension() {
        val rows = buildImportDisplayRows(
            layout = ImportListLayout.Flat(
                books = listOf(
                    book("1", "百年孤独.epub", imported = true),
                    book("2", "《三体》.epub", imported = true),
                )
            ),
            groupExpandOverrides = emptyMap(),
            manualGroupLabel = "手动选择",
        )

        assertEquals(
            listOf("B", "S"),
            buildImportFastScrollLabels(
                rows = rows,
                sortBy = ImportSortBy.Name,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun fastScrollLabels_dateAndSizeSortAdaptGranularityAndFallBackCleanly() {
        val oct = Instant.parse("2026-10-05T08:00:00Z").toEpochMilli()
        val nov1 = Instant.parse("2026-11-10T08:00:00Z").toEpochMilli()
        val nov2 = Instant.parse("2026-11-18T08:00:00Z").toEpochMilli()
        val nov1Later = Instant.parse("2026-11-10T20:00:00Z").toEpochMilli()

        // Cross-month + missing date + imported tail
        val crossMonthRows = buildImportDisplayRows(
            layout = ImportListLayout.Flat(
                books = listOf(
                    book("1", "A.epub", lastModified = nov1),
                    book("2", "B.epub", lastModified = oct),
                    book("3", "C.epub", lastModified = 0L),
                    book("4", "D.epub", lastModified = oct, imported = true),
                )
            ),
            groupExpandOverrides = emptyMap(),
            manualGroupLabel = "手动选择",
        )
        assertEquals(
            listOf("2026-11", "2026-10", "—", "已导入"),
            buildImportFastScrollLabels(
                rows = crossMonthRows,
                sortBy = ImportSortBy.Date,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )

        // Same month, different days -> MM-dd
        val sameMonthRows = buildImportDisplayRows(
            layout = ImportListLayout.Flat(
                books = listOf(
                    book("1", "A.epub", lastModified = nov2),
                    book("2", "B.epub", lastModified = nov1),
                )
            ),
            groupExpandOverrides = emptyMap(),
            manualGroupLabel = "手动选择",
        )
        assertEquals(
            listOf("11-18", "11-10"),
            buildImportFastScrollLabels(
                rows = sameMonthRows,
                sortBy = ImportSortBy.Date,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )

        // All same day -> position fallback
        val sameDayRows = buildImportDisplayRows(
            layout = ImportListLayout.Flat(
                books = listOf(
                    book("1", "A.epub", lastModified = nov1),
                    book("2", "B.epub", lastModified = nov1Later),
                )
            ),
            groupExpandOverrides = emptyMap(),
            manualGroupLabel = "手动选择",
        )
        assertEquals(
            listOf("1 / 2", "2 / 2"),
            buildImportFastScrollLabels(
                rows = sameDayRows,
                sortBy = ImportSortBy.Date,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )

        // Size tiers across magnitudes
        val multiTierSizeRows = buildImportDisplayRows(
            layout = ImportListLayout.Flat(
                books = listOf(
                    book("1", "small.txt", size = 120L * 1024L),
                    book("2", "mid.epub", size = 3L * 1024L * 1024L),
                    book("3", "huge.epub", size = 150L * 1024L * 1024L),
                )
            ),
            groupExpandOverrides = emptyMap(),
            manualGroupLabel = "手动选择",
        )
        assertEquals(
            listOf("< 500 KB", "1–5 MB", "100 MB+"),
            buildImportFastScrollLabels(
                rows = multiTierSizeRows,
                sortBy = ImportSortBy.Size,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )

        // Same size tier -> degrades to formattedSize
        val sameTierSizeRows = buildImportDisplayRows(
            layout = ImportListLayout.Flat(
                books = listOf(
                    book("1", "a.epub", size = 2L * 1024L * 1024L),
                    book("2", "b.epub", size = 4L * 1024L * 1024L),
                )
            ),
            groupExpandOverrides = emptyMap(),
            manualGroupLabel = "手动选择",
        )
        assertEquals(
            listOf("2.0 MB", "4.0 MB"),
            buildImportFastScrollLabels(
                rows = sameTierSizeRows,
                sortBy = ImportSortBy.Size,
                importedBucketLabel = "已导入",
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                zoneId = ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun groupComparator_sinksAllImportedAndTransferGroupsWhileKeepingPartialActive() {
        val tOld = Instant.parse("2026-08-01T00:00:00Z").toEpochMilli()
        val tMid = Instant.parse("2026-10-01T00:00:00Z").toEpochMilli()
        val tNew = Instant.parse("2026-12-01T00:00:00Z").toEpochMilli()

        val allImportedA = ImportCandidateGroup(
            directoryName = "A_已全导",
            books = listOf(book("a1", "a1.epub", size = 50L * 1024L, lastModified = tNew, imported = true)),
        )
        val transferringB = ImportCandidateGroup(
            directoryName = "B_下载中",
            books = listOf(
                book("b1", "b1.epub", lastModified = tMid, transferStatus = TransferStatus.Downloading),
                book("b2", "b2.epub", lastModified = tNew, imported = true),
            ),
        )
        val partialC = ImportCandidateGroup(
            directoryName = "C_部分导入",
            books = listOf(
                book("c1", "c1.epub", size = 10L * 1024L, lastModified = tNew, imported = false),
                book("c2", "c2.epub", size = 90L * 1024L, lastModified = tOld, imported = true),
            ),
        )
        val freshD = ImportCandidateGroup(
            directoryName = "D_全新目录",
            books = listOf(
                book("d1", "d1.epub", size = 20L * 1024L, lastModified = tOld, imported = false),
            ),
        )
        val allImportedZ = ImportCandidateGroup(
            directoryName = "Z_已全导",
            books = listOf(book("z1", "z1.epub", size = 5L * 1024L, lastModified = tOld, imported = true)),
        )

        val groups = listOf(allImportedZ, transferringB, freshD, allImportedA, partialC)

        val byNameAsc = sortImportGroups(groups, ImportSortBy.Name, ImportSortOrder.Ascending)
        assertEquals(
            listOf("C_部分导入", "D_全新目录", "B_下载中", "A_已全导", "Z_已全导"),
            byNameAsc.map { it.directoryName },
        )

        val byDateDesc = sortImportGroups(groups, ImportSortBy.Date, ImportSortOrder.Descending)
        assertEquals(
            listOf("C_部分导入", "D_全新目录", "B_下载中", "A_已全导", "Z_已全导"),
            byDateDesc.map { it.directoryName },
        )

        // Size uses unimported books for active groups (partialC=10KB < freshD=20KB)
        val bySizeDesc = sortImportGroups(groups, ImportSortBy.Size, ImportSortOrder.Descending)
        assertEquals(
            listOf("D_全新目录", "C_部分导入", "B_下载中", "A_已全导", "Z_已全导"),
            bySizeDesc.map { it.directoryName },
        )
    }

    @Test
    fun displayRows_sinksAllImportedRootAndFoldersWithDefaultCollapseAndSupportsOverride() {
        val layout = ImportListLayout.Grouped(
            manualBooks = listOf(book("m1", "手动已导.epub", imported = true)),
            standaloneBooks = listOf(book("r1", "根目录已导.epub", imported = true)),
            groups = listOf(
                ImportCandidateGroup(
                    directoryName = "Books/已全导",
                    books = listOf(book("i1", "旧书.epub", imported = true)),
                ),
                ImportCandidateGroup(
                    directoryName = "Books/部分导入",
                    books = listOf(
                        book("p1", "新书.epub", imported = false),
                        book("p2", "老书.epub", imported = true),
                    ),
                ),
            ),
        )

        val defaultRows = buildImportDisplayRows(
            layout = layout,
            manualGroupLabel = "手动选择",
        )
        val headers = defaultRows.filterIsInstance<ImportDisplayRow.FolderHeader>()
        assertEquals(
            listOf("_manual", "Books/部分导入", "/", "Books/已全导"),
            headers.map { it.sectionKey },
        )
        assertEquals(
            listOf(true, false, true, true),
            headers.map { it.isAllImported },
        )
        assertEquals(
            listOf(true, true, false, false),
            headers.map { it.isExpanded },
        )
        assertEquals(
            listOf("file:///m1", "file:///p1", "file:///p2"),
            defaultRows.filterIsInstance<ImportDisplayRow.BookItem>().map { it.book.uriString },
        )

        val overriddenRows = buildImportDisplayRows(
            layout = layout,
            groupExpandOverrides = mapOf(
                "Books/部分导入" to false,
                "Books/已全导" to true,
            ),
            manualGroupLabel = "手动选择",
        )
        assertEquals(
            listOf("file:///m1", "file:///i1"),
            overriddenRows.filterIsInstance<ImportDisplayRow.BookItem>().map { it.book.uriString },
        )
    }

    @Test
    fun displayRows_expandedSectionsFormStandaloneGroupsWhileAdjacentCollapsedMerge() {
        val layout = ImportListLayout.Grouped(
            groups = listOf(
                ImportCandidateGroup(
                    directoryName = "Books/科幻",
                    books = listOf(book("s1", "三体.epub"), book("s2", "沙丘.epub")),
                ),
                ImportCandidateGroup(
                    directoryName = "Books/文学",
                    books = listOf(book("l1", "百年孤独.epub"), book("l2", "活着.epub")),
                ),
                ImportCandidateGroup(
                    directoryName = "Books/轻小说",
                    books = listOf(book("n1", "刀剑神域.epub")),
                ),
                ImportCandidateGroup(
                    directoryName = "Books/已全导",
                    books = listOf(book("i1", "旧书.epub", imported = true)),
                ),
            ),
        )

        // All collapsed -> merged into a single big group
        val allCollapsedRows = buildImportDisplayRows(
            layout = layout,
            groupExpandOverrides = mapOf(
                "Books/科幻" to false,
                "Books/文学" to false,
                "Books/轻小说" to false,
            ),
            manualGroupLabel = "手动选择",
        )
        assertEquals(4, allCollapsedRows.size)
        val c0 = allCollapsedRows[0] as ImportDisplayRow.FolderHeader
        val c1 = allCollapsedRows[1] as ImportDisplayRow.FolderHeader
        val c2 = allCollapsedRows[2] as ImportDisplayRow.FolderHeader
        val c3 = allCollapsedRows[3] as ImportDisplayRow.FolderHeader
        assertEquals(true to false, c0.isGroupTop to c0.isGroupBottom)
        assertEquals(false to false, c1.isGroupTop to c1.isGroupBottom)
        assertEquals(false to false, c2.isGroupTop to c2.isGroupBottom)
        assertEquals(false to true, c3.isGroupTop to c3.isGroupBottom)

        // Middle item expanded -> acts as standalone group (16dp outer top on header, 16dp outer bottom on last book),
        // while adjacent collapsed neighbors close/open outer corners and remaining collapsed tail stays merged
        val middleExpandedRows = buildImportDisplayRows(
            layout = layout,
            groupExpandOverrides = mapOf(
                "Books/科幻" to false,
                "Books/文学" to true,
                "Books/轻小说" to false,
            ),
            manualGroupLabel = "手动选择",
        )
        assertEquals(6, middleExpandedRows.size)
        val beforeHeader = middleExpandedRows[0] as ImportDisplayRow.FolderHeader
        val expandedHeader = middleExpandedRows[1] as ImportDisplayRow.FolderHeader
        val expandedBook1 = middleExpandedRows[2] as ImportDisplayRow.BookItem
        val expandedBook2 = middleExpandedRows[3] as ImportDisplayRow.BookItem
        val afterFirstCollapsed = middleExpandedRows[4] as ImportDisplayRow.FolderHeader
        val afterLastCollapsed = middleExpandedRows[5] as ImportDisplayRow.FolderHeader

        assertEquals(true to true, beforeHeader.isGroupTop to beforeHeader.isGroupBottom)
        assertEquals(true to false, expandedHeader.isGroupTop to expandedHeader.isGroupBottom)
        assertEquals(1 to 3, expandedBook1.shapeIndex to expandedBook1.shapeCount)
        assertEquals(2 to 3, expandedBook2.shapeIndex to expandedBook2.shapeCount)
        assertEquals(true to false, afterFirstCollapsed.isGroupTop to afterFirstCollapsed.isGroupBottom)
        assertEquals(false to true, afterLastCollapsed.isGroupTop to afterLastCollapsed.isGroupBottom)
        assertTrue(middleExpandedRows.all { row ->
            when (row) {
                is ImportDisplayRow.FolderHeader -> !row.addBottomGap
                is ImportDisplayRow.BookItem -> !row.addBottomGap
            }
        })

        val manualWithUnheadedStandalone = buildImportDisplayRows(
            layout = ImportListLayout.Grouped(
                manualBooks = listOf(book("m1", "手动.epub")),
                standaloneBooks = listOf(book("r1", "根目录.epub")),
            ),
            manualGroupLabel = "手动选择",
        )
        assertEquals(3, manualWithUnheadedStandalone.size)
        val manualHeader = manualWithUnheadedStandalone[0] as ImportDisplayRow.FolderHeader
        val manualBook = manualWithUnheadedStandalone[1] as ImportDisplayRow.BookItem
        val standaloneBook = manualWithUnheadedStandalone[2] as ImportDisplayRow.BookItem
        assertEquals(true to false, manualHeader.isGroupTop to manualHeader.isGroupBottom)
        assertEquals(1 to 2, manualBook.shapeIndex to manualBook.shapeCount)
        assertTrue(manualBook.addBottomGap)
        assertEquals(0 to 1, standaloneBook.shapeIndex to standaloneBook.shapeCount)
        assertTrue(!standaloneBook.addBottomGap)
    }
}
