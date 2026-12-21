package com.dollchestra.aperire.ui.library

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.storage.SafDirectoryPermissions
import com.dollchestra.aperire.data.remote.transfer.CloudScannedBook
import com.dollchestra.aperire.data.remote.GoogleAuthCancelledException
import com.dollchestra.aperire.data.remote.GoogleAuthResolutionRequiredException
import com.dollchestra.aperire.data.repository.ExistingBookFingerprints
import com.dollchestra.aperire.data.storage.ScannedFile
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.StoragePermissionRevokedException
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.BookshelfIndexLocale
import com.dollchestra.aperire.domain.library.BookshelfTextBucketResolver
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.CloudDownloadRequest
import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.library.TransferDirection
import com.dollchestra.aperire.domain.library.TransferSnapshot
import com.dollchestra.aperire.domain.library.TransferStatus
import com.dollchestra.aperire.domain.library.TransferTask
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import com.dollchestra.aperire.domain.library.ImportSourceFilter
import com.dollchestra.aperire.domain.library.LocalImportRequest
import com.dollchestra.aperire.domain.library.PrecomputedTextSortKey
import com.dollchestra.aperire.domain.library.bookshelfTextComparator
import com.dollchestra.aperire.domain.library.comparePrecomputedTextKeys
import com.dollchestra.aperire.domain.library.precomputeTextSortKey
import com.dollchestra.aperire.domain.library.resolveBookshelfIndexLocale
import com.dollchestra.aperire.domain.system.CloudServiceType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val IMPORT_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

internal fun formatImportDate(epochMillis: Long): String? {
    if (epochMillis <= 0L) return null
    return Instant.ofEpochMilli(epochMillis)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
        .format(IMPORT_DATE_FORMATTER)
}

@Immutable
data class ImportCandidateBook(
    val uriString: String,
    val name: String,
    val size: Long,
    val isAlreadyInBookshelf: Boolean = false,
    val lastModified: Long = 0L,
    val sourceType: ImportSourceFilter = ImportSourceFilter.Local,
    val cloudSource: CloudImportSource? = null,
    val transferStatus: TransferStatus? = null,
    val transferProgress: Float? = null,
    val displayTitle: String = BookFormat.stripBookExtension(name).ifBlank { name },
    val extension: String = BookFormat.resolveExtension(name).uppercase(Locale.US),
    val formattedSize: String = size.formatFileSize(),
    val formattedDate: String? = formatImportDate(lastModified)
) {
    val isInActiveTransfer: Boolean
        get() = transferStatus?.isUnfinished == true

    val isSelectable: Boolean
        get() = !isAlreadyInBookshelf && !isInActiveTransfer
}

@Immutable
data class ImportCandidateGroup(
    val directoryName: String,
    val books: List<ImportCandidateBook>,
    val serviceType: CloudServiceType? = null,
    val selectableUris: Set<String> = books.asSequence()
        .filter { it.isSelectable }
        .map { it.uriString }
        .toSet()
)

@Immutable
sealed interface ImportListLayout {
    val isEmpty: Boolean

    @Immutable
    data class Grouped(
        val manualBooks: List<ImportCandidateBook> = emptyList(),
        val standaloneBooks: List<ImportCandidateBook> = emptyList(),
        val groups: List<ImportCandidateGroup> = emptyList(),
        val manualSelectableUris: Set<String> = manualBooks.asSequence()
            .filter { it.isSelectable }
            .map { it.uriString }
            .toSet(),
        val standaloneSelectableUris: Set<String> = standaloneBooks.asSequence()
            .filter { it.isSelectable }
            .map { it.uriString }
            .toSet()
    ) : ImportListLayout {
        override val isEmpty: Boolean
            get() = manualBooks.isEmpty() && standaloneBooks.isEmpty() && groups.isEmpty()
    }

    @Immutable
    data class Flat(
        val books: List<ImportCandidateBook> = emptyList()
    ) : ImportListLayout {
        override val isEmpty: Boolean
            get() = books.isEmpty()
    }
}

@Immutable
sealed interface ImportWorkspaceStage {
    @Immutable
    data class Scanning(val scannedCount: Int = 0) : ImportWorkspaceStage

    @Immutable
    data object NoDirectories : ImportWorkspaceStage

    @Immutable
    data object Empty : ImportWorkspaceStage

    @Immutable
    data class Ready(val layout: ImportListLayout) : ImportWorkspaceStage
}

@Immutable
data class BookImportUiState(
    val stage: ImportWorkspaceStage = ImportWorkspaceStage.Scanning(),
    val selectedUris: Set<String> = emptySet(),
    val selectedCategoryIds: Set<Long> = emptySet(),
    val allCategories: List<Category> = emptyList(),
    val mgmtSettings: BookManagementSettings = BookManagementSettings.DEFAULT,
    val selectedSourceFilter: ImportSourceFilter = ImportSourceFilter.All,
    val visibleSelectableUris: Set<String> = emptySet(),
    val isCloudScanning: Boolean = false,
    val cloudScanErrors: Map<CloudServiceType, String> = emptyMap(),
    val pendingDriveAuthScopes: List<String>? = null,
    val configuredCloudServices: Set<CloudServiceType> = emptySet(),
) {
    val isBusy: Boolean
        get() = stage is ImportWorkspaceStage.Scanning
    val isAllVisibleSelected: Boolean
        get() = visibleSelectableUris.isNotEmpty() && visibleSelectableUris.all { it in selectedUris }
}

internal sealed interface DirectoryScanInternalStage {
    data class Scanning(val count: Int) : DirectoryScanInternalStage
    data object NoDirectories : DirectoryScanInternalStage
    data object Empty : DirectoryScanInternalStage
    data class Ready(
        val standaloneBooks: List<ImportCandidateBook>,
        val groups: List<ImportCandidateGroup>
    ) : DirectoryScanInternalStage
}

internal data class ScanConfig(
    val scanDirectories: List<String>,
    val excludedDirectories: List<String>,
    val supportedExtensions: Set<String>,
    val minFileSizeKb: Int,
    val cloudScanDirectories: List<CloudScanDirectory> = emptyList()
)

private data class ImportDisplayOptions(
    val groupByDirectory: Boolean,
    val sortBy: ImportSortBy,
    val sortOrder: ImportSortOrder,
    val hideImportedBooks: Boolean,
    val sourceFilter: ImportSourceFilter,
    val indexLocale: BookshelfIndexLocale,
)

internal fun ImportCandidateBook.sortTitleText(): String = displayTitle.ifBlank { name }

internal fun ImportCandidateBook.matchesSourceFilter(filter: ImportSourceFilter): Boolean = when (filter) {
    ImportSourceFilter.All -> true
    else -> sourceType == filter
}

internal fun buildImportCandidateComparator(
    sortBy: ImportSortBy,
    sortOrder: ImportSortOrder,
    indexLocale: BookshelfIndexLocale = resolveBookshelfIndexLocale(),
    bucketResolver: BookshelfTextBucketResolver = androidBookshelfTextBucketResolver(indexLocale),
): Comparator<ImportCandidateBook> {
    val textComparator = bookshelfTextComparator(indexLocale, bucketResolver)
    val descending = sortOrder == ImportSortOrder.Descending
    val directed = Comparator<ImportCandidateBook> { a, b ->
        val primary = when (sortBy) {
            ImportSortBy.Name -> {
                val cmp = textComparator.compare(a.sortTitleText(), b.sortTitleText())
                if (descending) -cmp else cmp
            }
            ImportSortBy.Date -> compareDirectedOptionalDate(
                aDate = a.lastModified,
                bDate = b.lastModified,
                descending = descending,
            )
            ImportSortBy.Size -> {
                val cmp = a.size.compareTo(b.size)
                if (descending) -cmp else cmp
            }
        }
        if (primary != 0) return@Comparator primary
        val titleTie = textComparator.compare(a.sortTitleText(), b.sortTitleText())
        if (titleTie != 0) return@Comparator titleTie
        String.CASE_INSENSITIVE_ORDER.compare(a.name, b.name)
    }
    return compareBy<ImportCandidateBook> { it.isAlreadyInBookshelf }
        .thenBy { it.isInActiveTransfer }
        .then(directed)
}

internal fun importGroupStatusTier(books: List<ImportCandidateBook>): Int = when {
    books.any { it.isSelectable } -> 0
    books.any { it.isInActiveTransfer } -> 1
    else -> 2
}

internal fun isImportGroupAllImported(books: List<ImportCandidateBook>): Boolean =
    books.isNotEmpty() && books.all { it.isAlreadyInBookshelf }

private fun groupSortDate(group: ImportCandidateGroup, descending: Boolean): Long {
    var hasUnimported = false
    var unimportedBest = 0L
    var allBest = 0L
    for (book in group.books) {
        val ts = book.lastModified
        if (!book.isAlreadyInBookshelf) {
            hasUnimported = true
            if (ts > 0L) {
                unimportedBest = when {
                    unimportedBest == 0L -> ts
                    descending -> maxOf(unimportedBest, ts)
                    else -> minOf(unimportedBest, ts)
                }
            }
        }
        if (ts > 0L) {
            allBest = when {
                allBest == 0L -> ts
                descending -> maxOf(allBest, ts)
                else -> minOf(allBest, ts)
            }
        }
    }
    return if (hasUnimported) unimportedBest else allBest
}

private fun groupSortSize(group: ImportCandidateGroup): Long {
    var hasUnimported = false
    var unimportedTotal = 0L
    var allTotal = 0L
    for (book in group.books) {
        if (!book.isAlreadyInBookshelf) {
            hasUnimported = true
            unimportedTotal += book.size
        }
        allTotal += book.size
    }
    return if (hasUnimported) unimportedTotal else allTotal
}

private fun compareDirectedOptionalDate(aDate: Long, bDate: Long, descending: Boolean): Int = when {
    aDate <= 0L && bDate <= 0L -> 0
    aDate <= 0L -> 1
    bDate <= 0L -> -1
    else -> {
        val cmp = aDate.compareTo(bDate)
        if (descending) -cmp else cmp
    }
}

private class SortableImportBook(
    val book: ImportCandidateBook,
    val titleKey: PrecomputedTextSortKey,
)

internal fun sortImportCandidates(
    books: List<ImportCandidateBook>,
    sortBy: ImportSortBy,
    sortOrder: ImportSortOrder,
    indexLocale: BookshelfIndexLocale = resolveBookshelfIndexLocale(),
    bucketResolver: BookshelfTextBucketResolver = androidBookshelfTextBucketResolver(indexLocale),
): List<ImportCandidateBook> {
    if (books.size <= 1) return books
    val descending = sortOrder == ImportSortOrder.Descending
    val entries = Array(books.size) { idx ->
        val book = books[idx]
        SortableImportBook(
            book = book,
            titleKey = precomputeTextSortKey(book.sortTitleText(), bucketResolver),
        )
    }
    entries.sortWith { a, b ->
        val shelfCmp = a.book.isAlreadyInBookshelf.compareTo(b.book.isAlreadyInBookshelf)
        if (shelfCmp != 0) return@sortWith shelfCmp
        val transferCmp = a.book.isInActiveTransfer.compareTo(b.book.isInActiveTransfer)
        if (transferCmp != 0) return@sortWith transferCmp

        val primary = when (sortBy) {
            ImportSortBy.Name -> comparePrecomputedTextKeys(a.titleKey, b.titleKey, indexLocale, descending)
            ImportSortBy.Date -> compareDirectedOptionalDate(a.book.lastModified, b.book.lastModified, descending)
            ImportSortBy.Size -> {
                val cmp = a.book.size.compareTo(b.book.size)
                if (descending) -cmp else cmp
            }
        }
        if (primary != 0) return@sortWith primary

        val titleTie = comparePrecomputedTextKeys(a.titleKey, b.titleKey, indexLocale)
        if (titleTie != 0) return@sortWith titleTie
        String.CASE_INSENSITIVE_ORDER.compare(a.book.name, b.book.name)
    }
    return List(entries.size) { entries[it].book }
}

private class SortableImportGroup(
    val group: ImportCandidateGroup,
    val statusTier: Int,
    val sortMetric: Long,
    val dirNameKey: PrecomputedTextSortKey,
)

internal fun sortImportGroups(
    groups: List<ImportCandidateGroup>,
    sortBy: ImportSortBy,
    sortOrder: ImportSortOrder,
    indexLocale: BookshelfIndexLocale = resolveBookshelfIndexLocale(),
    bucketResolver: BookshelfTextBucketResolver = androidBookshelfTextBucketResolver(indexLocale),
): List<ImportCandidateGroup> {
    if (groups.size <= 1) return groups
    val descending = sortOrder == ImportSortOrder.Descending
    val entries = Array(groups.size) { idx ->
        val group = groups[idx]
        SortableImportGroup(
            group = group,
            statusTier = importGroupStatusTier(group.books),
            sortMetric = when (sortBy) {
                ImportSortBy.Name -> 0L
                ImportSortBy.Date -> groupSortDate(group, descending)
                ImportSortBy.Size -> groupSortSize(group)
            },
            dirNameKey = precomputeTextSortKey(group.directoryName, bucketResolver),
        )
    }
    entries.sortWith { a, b ->
        val tierCmp = a.statusTier.compareTo(b.statusTier)
        if (tierCmp != 0) return@sortWith tierCmp

        val primary = when (sortBy) {
            ImportSortBy.Name -> comparePrecomputedTextKeys(a.dirNameKey, b.dirNameKey, indexLocale, descending)
            ImportSortBy.Date -> compareDirectedOptionalDate(a.sortMetric, b.sortMetric, descending)
            ImportSortBy.Size -> {
                val cmp = a.sortMetric.compareTo(b.sortMetric)
                if (descending) -cmp else cmp
            }
        }
        if (primary != 0) return@sortWith primary

        val dirTie = comparePrecomputedTextKeys(a.dirNameKey, b.dirNameKey, indexLocale)
        if (dirTie != 0) return@sortWith dirTie
        (a.group.serviceType?.ordinal ?: -1).compareTo(b.group.serviceType?.ordinal ?: -1)
    }
    return List(entries.size) { entries[it].group }
}

private data class CloudScanStatus(
    val isCloudScanning: Boolean,
    val cloudScanErrors: Map<CloudServiceType, String>,
    val pendingDriveAuthScopes: List<String>?,
    val configuredCloudServices: Set<CloudServiceType>,
)

internal data class ResolvedStageWithVisible(
    val stage: ImportWorkspaceStage,
    val visibleSelectableUris: Set<String>,
    val sourceFilter: ImportSourceFilter,
)

internal fun resolveScopedSelectedUris(
    selectedUris: Set<String>,
    visibleSelectableUris: Set<String>,
): Set<String> = if (selectedUris.isEmpty() || visibleSelectableUris.isEmpty()) {
    emptySet()
} else {
    selectedUris intersect visibleSelectableUris
}

private data class CandidateLayoutInput(
    val manualBooks: List<ImportCandidateBook>,
    val directoryStage: DirectoryScanInternalStage
)

internal data class SelectionWorkspaceSnapshot(
    val manualBooks: List<ImportCandidateBook> = emptyList(),
    val directoryStage: DirectoryScanInternalStage = DirectoryScanInternalStage.Scanning(0),
    val selectedUris: Set<String> = emptySet()
)

private fun extractDirBooks(dirStage: DirectoryScanInternalStage): List<ImportCandidateBook> {
    return (dirStage as? DirectoryScanInternalStage.Ready)?.let { ready ->
        ready.standaloneBooks + ready.groups.flatMap { it.books }
    }.orEmpty()
}

internal data class TransferOverlay(
    val status: TransferStatus,
    val progress: Float?,
)

internal fun buildTransferOverlayMap(snapshot: TransferSnapshot): Map<String, TransferOverlay> {
    if (snapshot.tasks.isEmpty()) return emptyMap()
    // 仅暴露活跃传输与最新 Failed 态；Completed / Cancelled 不覆写在架状态，避免删书后被历史传输记录锁死。
    val bestByUri = HashMap<String, TransferTask>(snapshot.tasks.size)
    for (task in snapshot.tasks) {
        val uri = when (task.direction) {
            TransferDirection.Download -> task.source?.canonicalUri
            TransferDirection.LocalImport -> task.localFileUri
            TransferDirection.Upload -> null
        } ?: continue
        val existing = bestByUri[uri]
        val shouldReplace = when {
            existing == null -> true
            task.status.isUnfinished && !existing.status.isUnfinished -> true
            !task.status.isUnfinished && existing.status.isUnfinished -> false
            else -> task.updatedAtMillis >= existing.updatedAtMillis
        }
        if (shouldReplace) {
            bestByUri[uri] = task
        }
    }
    val result = HashMap<String, TransferOverlay>(bestByUri.size)
    for ((uri, task) in bestByUri) {
        if (task.status.isUnfinished || task.status == TransferStatus.Failed) {
            result[uri] = TransferOverlay(
                status = task.status,
                progress = task.progress
            )
        }
    }
    return result
}

internal fun buildTransferProgressMap(snapshot: TransferSnapshot): Map<String, Float> {
    if (snapshot.tasks.isEmpty()) return emptyMap()
    val result = HashMap<String, Float>()
    for (task in snapshot.tasks) {
        if (!task.status.isUnfinished) continue
        val progress = task.progress ?: continue
        val uri = when (task.direction) {
            TransferDirection.Download -> task.source?.canonicalUri
            TransferDirection.LocalImport -> task.localFileUri
            TransferDirection.Upload -> null
        } ?: continue
        result.putIfAbsent(uri, progress)
    }
    return result
}

internal fun buildTransferStatusOverlays(snapshot: TransferSnapshot): Map<String, TransferOverlay> {
    val full = buildTransferOverlayMap(snapshot)
    if (full.isEmpty()) return emptyMap()
    return full.mapValues { (_, overlay) ->
        if (overlay.progress == null) overlay else TransferOverlay(status = overlay.status, progress = null)
    }
}

private fun ImportCandidateBook.applyRuntimeState(
    fingerprints: ExistingBookFingerprints?,
    overlays: Map<String, TransferOverlay>,
): ImportCandidateBook {
    val nextInBookshelf = fingerprints?.matches(uriString, name, size) ?: isAlreadyInBookshelf
    val overlay = overlays[uriString]
    val nextStatus = overlay?.status
    val nextProgress = overlay?.progress
    return if (
        nextInBookshelf == isAlreadyInBookshelf &&
        nextStatus == transferStatus &&
        nextProgress == transferProgress
    ) {
        this
    } else {
        copy(
            isAlreadyInBookshelf = nextInBookshelf,
            transferStatus = nextStatus,
            transferProgress = nextProgress
        )
    }
}

private fun applyRuntimeStateToList(
    books: List<ImportCandidateBook>,
    fingerprints: ExistingBookFingerprints?,
    overlays: Map<String, TransferOverlay>,
): List<ImportCandidateBook> {
    var changed = false
    val mapped = ArrayList<ImportCandidateBook>(books.size)
    for (book in books) {
        val next = book.applyRuntimeState(fingerprints, overlays)
        if (next !== book) changed = true
        mapped.add(next)
    }
    return if (changed) mapped else books
}

private fun DirectoryScanInternalStage.applyRuntimeState(
    fingerprints: ExistingBookFingerprints?,
    overlays: Map<String, TransferOverlay>,
): DirectoryScanInternalStage = when (this) {
    is DirectoryScanInternalStage.Ready -> {
        val nextStandalone = applyRuntimeStateToList(standaloneBooks, fingerprints, overlays)
        var groupsChanged = false
        val nextGroups = ArrayList<ImportCandidateGroup>(groups.size)
        for (group in groups) {
            val nextBooks = applyRuntimeStateToList(group.books, fingerprints, overlays)
            if (nextBooks !== group.books) {
                groupsChanged = true
                nextGroups.add(
                    ImportCandidateGroup(
                        directoryName = group.directoryName,
                        books = nextBooks,
                        serviceType = group.serviceType
                    )
                )
            } else {
                nextGroups.add(group)
            }
        }
        if (nextStandalone === standaloneBooks && !groupsChanged) {
            this
        } else {
            DirectoryScanInternalStage.Ready(
                standaloneBooks = nextStandalone,
                groups = nextGroups
            )
        }
    }
    else -> this
}

internal suspend fun collectScanTriggers(
    scanConfigFlow: Flow<ScanConfig>,
    refreshTrigger: Flow<Long>,
    onScan: suspend (ScanConfig) -> Unit
) {
    combine(
        scanConfigFlow.distinctUntilChanged(),
        refreshTrigger,
    ) { config, _ ->
        config
    }.collectLatest { config ->
        onScan(config)
    }
}

/**
 * Single synchronization boundary for candidate lists and user selection across IO picks and directory scans.
 */
internal class BookImportSelectionCoordinator {
    private val lock = Any()
    private var manualBooks: List<ImportCandidateBook> = emptyList()
    private var directoryStage: DirectoryScanInternalStage = DirectoryScanInternalStage.Scanning(0)
    // Populated only while directoryStage is Scanning so an in-flight refresh does not drop prior selections.
    private var retainedDirBooksDuringScan: List<ImportCandidateBook> = emptyList()
    private var existingFingerprints: ExistingBookFingerprints? = null
    private var transferOverlays: Map<String, TransferOverlay> = emptyMap()
    private var previousSelectableUris: Set<String> = emptySet()
    private var selectedUris: Set<String> = emptySet()
    private var activeSelectableUriSet: Set<String> = emptySet()

    private val _snapshot = MutableStateFlow(SelectionWorkspaceSnapshot())
    val snapshot: StateFlow<SelectionWorkspaceSnapshot> = _snapshot.asStateFlow()

    fun appendManualBooks(candidates: List<ImportCandidateBook>) {
        if (candidates.isEmpty()) return
        synchronized(lock) {
            val existingUris = manualBooks.mapTo(HashSet(manualBooks.size)) { it.uriString }
            val newCandidates = candidates
                .distinctBy { it.uriString }
                .filter { it.uriString !in existingUris }
                .map { it.applyRuntimeState(existingFingerprints, transferOverlays) }
            if (newCandidates.isEmpty()) return
            manualBooks = newCandidates + manualBooks
            reconcileSelectionAndCacheLocked()
            publishLocked()
        }
    }

    fun markScanningStarted() {
        synchronized(lock) {
            val current = directoryStage
            if (current is DirectoryScanInternalStage.Ready) {
                retainedDirBooksDuringScan = extractDirBooks(current)
            }
            directoryStage = DirectoryScanInternalStage.Scanning(0)
            activeSelectableUriSet = collectCurrentSelectableUrisLocked(includeRetained = false)
            publishLocked()
        }
    }

    fun updateScanningProgress(count: Int) {
        synchronized(lock) {
            val current = directoryStage
            if (current is DirectoryScanInternalStage.Scanning && current.count != count) {
                directoryStage = current.copy(count = count)
                publishLocked()
            }
        }
    }

    fun applyDirectoryScanResult(stage: DirectoryScanInternalStage) {
        synchronized(lock) {
            val projected = stage.applyRuntimeState(existingFingerprints, transferOverlays)
            directoryStage = projected
            retainedDirBooksDuringScan = emptyList()
            reconcileSelectionAndCacheLocked()
            publishLocked()
        }
    }

    fun applyExistingFingerprints(fingerprints: ExistingBookFingerprints) {
        synchronized(lock) {
            if (fingerprints == existingFingerprints) return
            existingFingerprints = fingerprints
            reapplyRuntimeStateLocked()
        }
    }

    fun applyTransferOverlays(overlays: Map<String, TransferOverlay>) {
        synchronized(lock) {
            if (overlays == transferOverlays) return
            transferOverlays = overlays
            reapplyRuntimeStateLocked()
        }
    }

    private fun reapplyRuntimeStateLocked() {
        val updatedManual = applyRuntimeStateToList(manualBooks, existingFingerprints, transferOverlays)
        val updatedStage = directoryStage.applyRuntimeState(existingFingerprints, transferOverlays)
        val updatedRetained = if (retainedDirBooksDuringScan.isEmpty()) {
            retainedDirBooksDuringScan
        } else {
            applyRuntimeStateToList(retainedDirBooksDuringScan, existingFingerprints, transferOverlays)
        }
        if (updatedManual === manualBooks &&
            updatedStage === directoryStage &&
            updatedRetained === retainedDirBooksDuringScan
        ) {
            return
        }
        manualBooks = updatedManual
        directoryStage = updatedStage
        retainedDirBooksDuringScan = updatedRetained
        val activeUris = collectCurrentSelectableUrisLocked(includeRetained = false)
        val retainedUris = if (retainedDirBooksDuringScan.isEmpty()) {
            activeUris
        } else {
            collectCurrentSelectableUrisLocked(includeRetained = true)
        }
        // 运行时状态变化仅剔除进入传输/已入库而不再可选的条目，不主动替用户重勾失败、取消或重新释放的条目
        selectedUris = selectedUris intersect retainedUris
        previousSelectableUris = retainedUris
        activeSelectableUriSet = activeUris
        publishLocked()
    }

    fun toggleSelectAllForVisible(visibleSelectableUris: Set<String>) {
        synchronized(lock) {
            val validVisible = visibleSelectableUris intersect activeSelectableUriSet
            if (validVisible.isEmpty()) return
            val allVisibleSelected = validVisible.all { it in selectedUris }
            val next = if (allVisibleSelected) {
                selectedUris - validVisible
            } else {
                selectedUris + validVisible
            }
            if (next == selectedUris) return
            selectedUris = next
            publishLocked()
        }
    }

    fun toggleBook(uriString: String, checked: Boolean) {
        synchronized(lock) {
            val next = if (checked && uriString in activeSelectableUriSet) {
                selectedUris + uriString
            } else {
                selectedUris - uriString
            }
            if (next == selectedUris) return
            selectedUris = next
            publishLocked()
        }
    }

    fun toggleGroup(uris: Set<String>, selectAll: Boolean) {
        synchronized(lock) {
            val next = if (selectAll) {
                selectedUris + (uris intersect activeSelectableUriSet)
            } else {
                selectedUris - uris
            }
            if (next == selectedUris) return
            selectedUris = next
            publishLocked()
        }
    }

    fun snapshotSelectedBooks(
        sourceFilter: ImportSourceFilter = ImportSourceFilter.All
    ): List<ImportCandidateBook> = synchronized(lock) {
        if (selectedUris.isEmpty()) return emptyList()
        val seen = HashSet<String>(selectedUris.size)
        val result = ArrayList<ImportCandidateBook>(selectedUris.size)
        fun collectFrom(books: List<ImportCandidateBook>) {
            for (book in books) {
                if (!book.isSelectable || book.uriString !in selectedUris) continue
                if (book.matchesSourceFilter(sourceFilter) && seen.add(book.uriString)) {
                    result.add(book)
                }
            }
        }
        collectFrom(manualBooks)
        val stage = directoryStage
        if (stage is DirectoryScanInternalStage.Ready) {
            collectFrom(stage.standaloneBooks)
            for (group in stage.groups) collectFrom(group.books)
        }
        result
    }

    private fun collectCurrentSelectableUrisLocked(includeRetained: Boolean): Set<String> {
        val result = HashSet<String>()
        fun addSelectable(books: List<ImportCandidateBook>) {
            for (book in books) {
                if (book.isSelectable) result.add(book.uriString)
            }
        }
        addSelectable(manualBooks)
        when (val stage = directoryStage) {
            is DirectoryScanInternalStage.Ready -> {
                addSelectable(stage.standaloneBooks)
                for (group in stage.groups) addSelectable(group.books)
            }
            is DirectoryScanInternalStage.Scanning -> {
                if (includeRetained) addSelectable(retainedDirBooksDuringScan)
            }
            else -> Unit
        }
        return result
    }

    private fun reconcileSelectionAndCacheLocked() {
        val activeUris = collectCurrentSelectableUrisLocked(includeRetained = false)
        val retainedUris = if (retainedDirBooksDuringScan.isEmpty()) {
            activeUris
        } else {
            collectCurrentSelectableUrisLocked(includeRetained = true)
        }
        val addedUris = retainedUris - previousSelectableUris
        selectedUris = (selectedUris intersect retainedUris) + addedUris
        previousSelectableUris = retainedUris
        activeSelectableUriSet = activeUris
    }

    private fun publishLocked() {
        _snapshot.value = SelectionWorkspaceSnapshot(
            manualBooks = manualBooks,
            directoryStage = directoryStage,
            selectedUris = selectedUris
        )
    }
}

data class PickedFileInfo(
    val uri: Uri,
    val name: String,
    val size: Long,
    val lastModified: Long = 0L
)

private val FILE_INFO_PROJECTION = arrayOf(
    OpenableColumns.DISPLAY_NAME,
    OpenableColumns.SIZE,
    DocumentsContract.Document.COLUMN_LAST_MODIFIED
)

internal fun getFileInfoFromUri(context: Context, uri: Uri): PickedFileInfo {
    var name = context.getString(R.string.bookshelf_unknown_book)
    var size = 0L
    var lastModified = 0L
    context.contentResolver.query(uri, FILE_INFO_PROJECTION, null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIndex != -1) {
                name = cursor.getString(nameIndex) ?: name
            }
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (sizeIndex != -1 && !cursor.isNull(sizeIndex)) {
                size = cursor.getLong(sizeIndex)
            }
            val modifiedIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            if (modifiedIndex != -1 && !cursor.isNull(modifiedIndex)) {
                lastModified = cursor.getLong(modifiedIndex)
            }
        }
    }
    return PickedFileInfo(uri, name, size, lastModified)
}

class BookImportViewModel(application: Application) : AndroidViewModel(application) {

    private val bookRepository = AppDataRegistry.bookRepository(application)
    private val bookLibraryService = AppDataRegistry.bookLibraryService(application)
    private val categoryRepository = AppDataRegistry.categoryRepository(application)
    private val bookManagementStore = AppDataRegistry.bookManagementSettingsStore(application)
    private val googleAuthManager = AppDataRegistry.googleAuthManager(application)
    private val cloudDirectoryScanner = AppDataRegistry.cloudDirectoryScanner(application)
    private val transferManager = AppDataRegistry.transferManager(application)

    private val _persistedUris = MutableStateFlow<Set<String>>(emptySet())
    val persistedUris: StateFlow<Set<String>> = _persistedUris.asStateFlow()

    val bookshelfBooks: StateFlow<List<Book>> = bookRepository.getAllBooks()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val existingFingerprintsState: StateFlow<ExistingBookFingerprints?> =
        bookLibraryService.observeExistingBookFingerprints()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = null
            )

    private val selectionCoordinator = BookImportSelectionCoordinator()
    private val _selectedCategoryIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _selectedSourceFilter = MutableStateFlow(ImportSourceFilter.All)
    private val _indexLocale = MutableStateFlow(resolveBookshelfIndexLocale())
    private val _isCloudScanning = MutableStateFlow(false)
    private val _cloudScanErrors = MutableStateFlow<Map<CloudServiceType, String>>(emptyMap())
    private val _pendingDriveAuthScopes = MutableStateFlow<List<String>?>(null)
    private val _refreshTrigger = MutableStateFlow(0L)
    private val forceRefreshPending = AtomicBoolean(false)

    val transferProgressByUri: StateFlow<Map<String, Float>> = transferManager.snapshot
        .map(::buildTransferProgressMap)
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = buildTransferProgressMap(transferManager.snapshot.value)
        )

    init {
        selectionCoordinator.applyTransferOverlays(
            buildTransferStatusOverlays(transferManager.snapshot.value)
        )

        viewModelScope.launch(Dispatchers.Default) {
            existingFingerprintsState
                .filterNotNull()
                .collect { fingerprints ->
                    selectionCoordinator.applyExistingFingerprints(fingerprints)
                }
        }

        viewModelScope.launch(Dispatchers.Default) {
            transferManager.snapshot
                .map(::buildTransferStatusOverlays)
                .distinctUntilChanged()
                .collect { overlays ->
                    selectionCoordinator.applyTransferOverlays(overlays)
                }
        }

        viewModelScope.launch {
            val activeCategoryId = categoryRepository.getSelectedCategoryId()
            if (activeCategoryId != null) {
                _selectedCategoryIds.update { current ->
                    if (current.isEmpty()) setOf(activeCategoryId) else current
                }
            }
        }

        viewModelScope.launch(Dispatchers.Default) {
            collectScanTriggers(
                scanConfigFlow = bookManagementStore.settingsState.map { settings ->
                    ScanConfig(
                        scanDirectories = settings.scanDirectories,
                        excludedDirectories = settings.excludedDirectories,
                        supportedExtensions = settings.supportedExtensions,
                        minFileSizeKb = settings.minFileSizeKb,
                        cloudScanDirectories = settings.cloudScanDirectories
                    )
                },
                refreshTrigger = _refreshTrigger,
                onScan = { config ->
                    val forceRefresh = forceRefreshPending.getAndSet(false)
                    performScan(config, forceRefresh = forceRefresh)
                }
            )
        }
    }

    private val resolvedWorkspaceStage: Flow<ResolvedStageWithVisible> = combine(
        selectionCoordinator.snapshot
            .map { CandidateLayoutInput(it.manualBooks, it.directoryStage) }
            .distinctUntilChanged(),
        combine(
            bookManagementStore.settingsState,
            _selectedSourceFilter,
            _indexLocale,
        ) { settings, sourceFilter, indexLocale ->
            ImportDisplayOptions(
                groupByDirectory = settings.importGroupByDirectory,
                sortBy = settings.importSortBy,
                sortOrder = settings.importSortOrder,
                hideImportedBooks = settings.hideImportedBooks,
                sourceFilter = sourceFilter,
                indexLocale = indexLocale,
            )
        }.distinctUntilChanged()
    ) { input, options ->
        buildWorkspaceStage(input, options)
    }.flowOn(Dispatchers.Default).distinctUntilChanged()

    private val selectedUrisFlow: Flow<Set<String>> = selectionCoordinator.snapshot
        .map { it.selectedUris }
        .distinctUntilChanged()

    private val configuredCloudServicesFlow: Flow<Set<CloudServiceType>> =
        AppDataRegistry.configuredCloudServicesFlow(application)

    private val cloudScanStatusFlow: Flow<CloudScanStatus> = combine(
        _isCloudScanning,
        _cloudScanErrors,
        _pendingDriveAuthScopes,
        configuredCloudServicesFlow,
    ) { isCloudScanning, errors, pendingScopes, configured ->
        CloudScanStatus(
            isCloudScanning = isCloudScanning,
            cloudScanErrors = errors,
            pendingDriveAuthScopes = pendingScopes,
            configuredCloudServices = configured,
        )
    }.distinctUntilChanged()

    private val workspaceCoreFlow = combine(
        resolvedWorkspaceStage,
        selectedUrisFlow,
        bookManagementStore.settingsState,
    ) { resolved, selectedUris, settings ->
        BookImportUiState(
            stage = resolved.stage,
            selectedUris = resolveScopedSelectedUris(selectedUris, resolved.visibleSelectableUris),
            mgmtSettings = settings,
            selectedSourceFilter = resolved.sourceFilter,
            visibleSelectableUris = resolved.visibleSelectableUris,
        )
    }

    val uiState: StateFlow<BookImportUiState> = combine(
        workspaceCoreFlow,
        categoryRepository.getAllCategories(),
        _selectedCategoryIds,
        cloudScanStatusFlow
    ) { core, categories, selectedCategoryIds, cloudStatus ->
        core.copy(
            selectedCategoryIds = selectedCategoryIds,
            allCategories = categories,
            isCloudScanning = cloudStatus.isCloudScanning,
            cloudScanErrors = cloudStatus.cloudScanErrors,
            pendingDriveAuthScopes = cloudStatus.pendingDriveAuthScopes,
            configuredCloudServices = cloudStatus.configuredCloudServices,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BookImportUiState()
    )

    private fun buildWorkspaceStage(
        input: CandidateLayoutInput,
        options: ImportDisplayOptions
    ): ResolvedStageWithVisible {
        return when (val dirStage = input.directoryStage) {
            is DirectoryScanInternalStage.Scanning -> ResolvedStageWithVisible(
                stage = ImportWorkspaceStage.Scanning(dirStage.count),
                visibleSelectableUris = emptySet(),
                sourceFilter = options.sourceFilter,
            )
            else -> {
                val bucketResolver = androidBookshelfTextBucketResolver(options.indexLocale)

                fun filterAndSort(books: List<ImportCandidateBook>): List<ImportCandidateBook> {
                    val filtered = books.filter { book ->
                        book.matchesSourceFilter(options.sourceFilter) &&
                            (!options.hideImportedBooks || !book.isAlreadyInBookshelf)
                    }
                    return sortImportCandidates(
                        books = filtered,
                        sortBy = options.sortBy,
                        sortOrder = options.sortOrder,
                        indexLocale = options.indexLocale,
                        bucketResolver = bucketResolver,
                    )
                }

                val readyStage = dirStage as? DirectoryScanInternalStage.Ready
                val layout = if (options.groupByDirectory) {
                    val displayManual = filterAndSort(input.manualBooks)
                    val displayStandalone = readyStage?.standaloneBooks?.let(::filterAndSort).orEmpty()
                    val filteredGroups = readyStage?.groups?.mapNotNull { group ->
                        val sorted = filterAndSort(group.books)
                        if (sorted.isNotEmpty()) {
                            ImportCandidateGroup(
                                directoryName = group.directoryName,
                                books = sorted,
                                serviceType = group.serviceType
                            )
                        } else {
                            null
                        }
                    }.orEmpty()
                    ImportListLayout.Grouped(
                        manualBooks = displayManual,
                        standaloneBooks = displayStandalone,
                        groups = sortImportGroups(
                            groups = filteredGroups,
                            sortBy = options.sortBy,
                            sortOrder = options.sortOrder,
                            indexLocale = options.indexLocale,
                            bucketResolver = bucketResolver,
                        )
                    )
                } else {
                    val allRaw = buildList {
                        addAll(input.manualBooks)
                        if (readyStage != null) {
                            addAll(readyStage.standaloneBooks)
                            readyStage.groups.forEach { addAll(it.books) }
                        }
                    }
                    ImportListLayout.Flat(books = filterAndSort(allRaw))
                }

                val visibleSelectableUris = when (layout) {
                    is ImportListLayout.Grouped -> buildSet {
                        addAll(layout.manualSelectableUris)
                        addAll(layout.standaloneSelectableUris)
                        layout.groups.forEach { addAll(it.selectableUris) }
                    }
                    is ImportListLayout.Flat -> layout.books.asSequence()
                        .filter { it.isSelectable }
                        .map { it.uriString }
                        .toSet()
                }

                val stage = when {
                    !layout.isEmpty -> ImportWorkspaceStage.Ready(layout)
                    dirStage is DirectoryScanInternalStage.NoDirectories && input.manualBooks.isEmpty() ->
                        ImportWorkspaceStage.NoDirectories
                    else -> ImportWorkspaceStage.Empty
                }
                ResolvedStageWithVisible(
                    stage = stage,
                    visibleSelectableUris = visibleSelectableUris,
                    sourceFilter = options.sourceFilter,
                )
            }
        }
    }

    fun onFilesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            uris.forEach { uri ->
                if (uri.scheme == "content") {
                    try {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    } catch (_: SecurityException) {}
                }
            }

            val supportedExtensions = bookManagementStore.settingsState.value
                .supportedExtensions.map { it.lowercase() }.toSet()

            val validFiles = uris.mapNotNull { uri ->
                val info = getFileInfoFromUri(context, uri)
                val ext = BookFormat.resolveExtension(info.name)
                if (ext in supportedExtensions) info else null
            }
            if (validFiles.isEmpty()) return@launch

            awaitInitialExistingFingerprints()
            val candidateBooks = validFiles.map { item ->
                ImportCandidateBook(
                    uriString = item.uri.toString(),
                    name = item.name,
                    size = item.size,
                    lastModified = item.lastModified
                )
            }

            selectionCoordinator.appendManualBooks(candidateBooks)
        }
    }

    private suspend fun awaitInitialExistingFingerprints() {
        val fingerprints = existingFingerprintsState.filterNotNull().first()
        selectionCoordinator.applyExistingFingerprints(fingerprints)
    }

    fun refreshScan() {
        forceRefreshPending.set(true)
        _refreshTrigger.update { it + 1 }
    }

    private fun buildLocalScanResult(
        scanned: List<ScannedFile>
    ): Pair<List<ImportCandidateBook>, List<ImportCandidateGroup>> {
        if (scanned.isEmpty()) return emptyList<ImportCandidateBook>() to emptyList()
        val standalone = ArrayList<ImportCandidateBook>()
        val groupBuckets = LinkedHashMap<String, MutableList<ImportCandidateBook>>()
        for (file in scanned) {
            val candidate = ImportCandidateBook(
                uriString = file.uri.toString(),
                name = file.name,
                size = file.size,
                lastModified = file.lastModified,
                sourceType = ImportSourceFilter.Local
            )
            if (file.directoryName.isEmpty()) {
                standalone.add(candidate)
            } else {
                groupBuckets.getOrPut(file.directoryName) { ArrayList() }.add(candidate)
            }
        }
        val groups = groupBuckets.map { (dirName, books) ->
            ImportCandidateGroup(directoryName = dirName, books = books)
        }
        return standalone to groups
    }

    private fun buildCloudGroups(
        books: List<CloudScannedBook>,
    ): List<ImportCandidateGroup> {
        val cloudGroupBuckets = LinkedHashMap<Pair<CloudServiceType, String>, MutableList<ImportCandidateBook>>()
        for (book in books) {
            val canonicalUri = book.source.canonicalUri
            val sourceFilter = when (book.source.serviceType) {
                CloudServiceType.WebDAV -> ImportSourceFilter.WebDAV
                CloudServiceType.S3 -> ImportSourceFilter.S3
                CloudServiceType.GoogleDrive -> ImportSourceFilter.GoogleDrive
                CloudServiceType.OneDrive -> ImportSourceFilter.OneDrive
            }
            val candidate = ImportCandidateBook(
                uriString = canonicalUri,
                name = book.name,
                size = book.size,
                lastModified = book.lastModifiedMillis,
                sourceType = sourceFilter,
                cloudSource = book.source
            )
            val groupKey = book.source.serviceType to book.directoryDisplayName
            cloudGroupBuckets.getOrPut(groupKey) { ArrayList() }.add(candidate)
        }
        return cloudGroupBuckets.map { (key, groupBooks) ->
            ImportCandidateGroup(
                directoryName = key.second,
                books = groupBooks,
                serviceType = key.first
            )
        }
    }

    private suspend fun performScan(
        config: ScanConfig,
        forceRefresh: Boolean = false
    ) {
        currentCoroutineContext().ensureActive()

        val hasLocalDirs = config.scanDirectories.isNotEmpty()
        val hasCloudDirs = config.cloudScanDirectories.isNotEmpty()

        _cloudScanErrors.value = emptyMap()
        _pendingDriveAuthScopes.value = null
        _isCloudScanning.value = false

        if (!hasLocalDirs && !hasCloudDirs) {
            selectionCoordinator.applyDirectoryScanResult(DirectoryScanInternalStage.NoDirectories)
            return
        }

        val cachedLocal = if (hasLocalDirs && !forceRefresh) {
            bookLibraryService.readCachedLocalScan(
                scanDirectories = config.scanDirectories,
                excludedDirectories = config.excludedDirectories,
                supportedExtensions = config.supportedExtensions,
                minFileSizeKb = config.minFileSizeKb,
            )
        } else {
            null
        }
        val cloudCacheLookup = if (hasCloudDirs) {
            cloudDirectoryScanner.readCachedScanState(
                directories = config.cloudScanDirectories,
                supportedExtensions = config.supportedExtensions,
                minFileSizeKb = config.minFileSizeKb
            )
        } else {
            null
        }

        val needsLocalScan = hasLocalDirs && cachedLocal == null
        val needsCloudScan = hasCloudDirs && (forceRefresh || cloudCacheLookup == null || !cloudCacheLookup.hasAllFresh)
        val initialLocal = cachedLocal?.let(::buildLocalScanResult) ?: (emptyList<ImportCandidateBook>() to emptyList())
        val initialCloudGroups = cloudCacheLookup?.takeIf { it.hasAnyCached }?.let { buildCloudGroups(it.cachedBooks) }.orEmpty()
        val hasInstantContent = initialLocal.first.isNotEmpty() || initialLocal.second.isNotEmpty() || initialCloudGroups.isNotEmpty()

        if (!hasInstantContent && (needsLocalScan || needsCloudScan)) {
            selectionCoordinator.markScanningStarted()
        }

        val publishLock = Any()
        var currentLocalStandalone = initialLocal.first
        var currentLocalGroups = initialLocal.second
        var currentCloudGroups = initialCloudGroups
        var localHadRevokedPermission = false
        var hasShownAnyContent = hasInstantContent

        fun publishMergedSnapshot(noDirectoriesOnEmpty: Boolean = false) {
            val standalone: List<ImportCandidateBook>
            val groups: List<ImportCandidateGroup>
            synchronized(publishLock) {
                standalone = currentLocalStandalone
                groups = currentLocalGroups + currentCloudGroups
                if (standalone.isNotEmpty() || groups.isNotEmpty()) {
                    hasShownAnyContent = true
                }
            }
            val stage = when {
                standalone.isNotEmpty() || groups.isNotEmpty() -> DirectoryScanInternalStage.Ready(
                    standaloneBooks = standalone,
                    groups = groups
                )
                noDirectoriesOnEmpty -> DirectoryScanInternalStage.NoDirectories
                else -> DirectoryScanInternalStage.Empty
            }
            selectionCoordinator.applyDirectoryScanResult(stage)
        }

        try {
            val scanJob = currentCoroutineContext()[Job]
            awaitInitialExistingFingerprints()
            currentCoroutineContext().ensureActive()

            if (!needsLocalScan && !needsCloudScan) {
                publishMergedSnapshot()
                return
            }

            if (hasInstantContent) {
                publishMergedSnapshot()
            }

            val scanSettings = BookManagementSettings(
                scanDirectories = config.scanDirectories,
                excludedDirectories = config.excludedDirectories,
                supportedExtensions = config.supportedExtensions,
                minFileSizeKb = config.minFileSizeKb
            )

            coroutineScope {
                val localDeferred = if (needsLocalScan) {
                    async(Dispatchers.IO) {
                        val scanned = try {
                            bookLibraryService.scanCandidateFiles(
                                settings = scanSettings,
                                forceRefresh = forceRefresh,
                            ) { count, _ ->
                                if (scanJob?.isActive == true && !hasShownAnyContent) {
                                    selectionCoordinator.updateScanningProgress(count)
                                }
                            }
                        } catch (_: SecurityException) {
                            localHadRevokedPermission = true
                            emptyList()
                        } catch (_: StoragePermissionRevokedException) {
                            localHadRevokedPermission = true
                            emptyList()
                        }
                        currentCoroutineContext().ensureActive()
                        val (standalone, groups) = buildLocalScanResult(scanned)
                        synchronized(publishLock) {
                            currentLocalStandalone = standalone
                            currentLocalGroups = groups
                        }
                        if (standalone.isNotEmpty() || groups.isNotEmpty() || !needsCloudScan) {
                            publishMergedSnapshot(noDirectoriesOnEmpty = !hasCloudDirs && localHadRevokedPermission)
                        }
                    }
                } else {
                    null
                }

                val cloudDeferred = if (needsCloudScan) {
                    async(Dispatchers.IO) {
                        _isCloudScanning.value = true
                        try {
                            val streamPartialToUi = initialCloudGroups.isEmpty()
                            val report = cloudDirectoryScanner.scanBoundDirectories(
                                directories = config.cloudScanDirectories,
                                supportedExtensions = config.supportedExtensions,
                                minFileSizeKb = config.minFileSizeKb,
                                forceRefresh = forceRefresh,
                                onProgress = { cloudCount ->
                                    if (scanJob?.isActive == true && !hasShownAnyContent) {
                                        selectionCoordinator.updateScanningProgress(cloudCount)
                                    }
                                },
                                onPartialBooks = if (streamPartialToUi) {
                                    { partialCloudBooks ->
                                        if (scanJob?.isActive == true) {
                                            val partialGroups = buildCloudGroups(partialCloudBooks)
                                            synchronized(publishLock) {
                                                currentCloudGroups = partialGroups
                                            }
                                            if (partialGroups.isNotEmpty()) {
                                                publishMergedSnapshot()
                                            }
                                        }
                                    }
                                } else {
                                    null
                                }
                            )

                            currentCoroutineContext().ensureActive()

                            val errorMessages = mutableMapOf<CloudServiceType, String>()
                            var driveResolutionScopes: List<String>? = null
                            for ((service, error) in report.errorsByService) {
                                if (service == CloudServiceType.GoogleDrive && error is GoogleAuthResolutionRequiredException) {
                                    driveResolutionScopes = error.requiredScopes
                                } else {
                                    errorMessages[service] = error.message ?: error.javaClass.simpleName
                                }
                            }
                            _pendingDriveAuthScopes.value = driveResolutionScopes
                            _cloudScanErrors.value = errorMessages

                            val freshCloudGroups = if (report.books.isNotEmpty()) {
                                buildCloudGroups(report.books)
                            } else {
                                emptyList()
                            }
                            synchronized(publishLock) {
                                currentCloudGroups = freshCloudGroups
                            }
                        } finally {
                            _isCloudScanning.value = false
                        }
                    }
                } else {
                    null
                }

                localDeferred?.await()
                cloudDeferred?.await()
            }

            currentCoroutineContext().ensureActive()
            publishMergedSnapshot(noDirectoriesOnEmpty = !hasCloudDirs && localHadRevokedPermission)
        } catch (e: CancellationException) {
            _isCloudScanning.value = false
            throw e
        }
    }

    fun onHostResumed() {
        googleAuthManager.cancelAwaitingBrowserOnResume()
        refreshPersistedUris()
    }

    fun refreshPersistedUris() {
        viewModelScope.launch {
            _persistedUris.value = SafDirectoryPermissions.queryPersistedReadUris(getApplication())
        }
    }

    fun authorizeGoogleDrive(activity: Activity) {
        val scopes = _pendingDriveAuthScopes.value ?: return
        viewModelScope.launch {
            googleAuthManager.authorizeScopes(activity, scopes)
                .onSuccess { refreshScan() }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    if (err !is GoogleAuthCancelledException) {
                        _cloudScanErrors.update { current ->
                            current + (CloudServiceType.GoogleDrive to (err.message ?: err.javaClass.simpleName))
                        }
                    }
                }
        }
    }

    fun setSourceFilter(filter: ImportSourceFilter) {
        _selectedSourceFilter.value = filter
    }

    fun updateIndexLocale(indexLocale: BookshelfIndexLocale) {
        _indexLocale.value = indexLocale
    }

    fun toggleSelectAllVisible() {
        selectionCoordinator.toggleSelectAllForVisible(uiState.value.visibleSelectableUris)
    }

    fun toggleBook(uriString: String, checked: Boolean) {
        selectionCoordinator.toggleBook(uriString, checked)
    }

    fun toggleGroup(uris: Set<String>, selectAll: Boolean) {
        selectionCoordinator.toggleGroup(uris, selectAll)
    }

    fun toggleCategory(categoryId: Long) {
        _selectedCategoryIds.update { current ->
            if (categoryId in current) current - categoryId else current + categoryId
        }
    }

    fun createCategoryForImport(
        name: String,
        autoRule: CategoryAutoRule? = null,
        onCreated: ((Long) -> Unit)? = null
    ) {
        val sanitized = Category.sanitizeName(name)
        if (sanitized.isEmpty()) return
        viewModelScope.launch {
            val saved = categoryRepository.createCategory(
                name = sanitized,
                autoRule = autoRule
            )
            _selectedCategoryIds.update { it + saved.id }
            onCreated?.invoke(saved.id)
        }
    }

    fun executeConfirmedImport(onCompleted: () -> Unit) {
        val selectedBooks = selectionCoordinator.snapshotSelectedBooks(_selectedSourceFilter.value)
        if (selectedBooks.isEmpty()) return

        val categoryIds = _selectedCategoryIds.value.toList()
        val (cloudBooks, localBooks) = selectedBooks.partition { it.cloudSource != null }

        if (cloudBooks.isNotEmpty()) {
            val cloudRequests = cloudBooks.mapNotNull { candidate ->
                val source = candidate.cloudSource ?: return@mapNotNull null
                CloudDownloadRequest(
                    fileName = candidate.name,
                    displayTitle = candidate.displayTitle,
                    source = source,
                    fileSize = candidate.size,
                    targetCategoryIds = categoryIds,
                )
            }
            transferManager.enqueueDownloads(cloudRequests)
        }

        if (localBooks.isNotEmpty()) {
            val localRequests = localBooks.map { candidate ->
                LocalImportRequest(
                    uriString = candidate.uriString,
                    fileName = candidate.name,
                    displayTitle = candidate.displayTitle,
                    fileSize = candidate.size,
                    knownLastModified = candidate.lastModified,
                    targetCategoryIds = categoryIds,
                    isReference = true,
                )
            }
            transferManager.enqueueLocalImports(localRequests)
        }

        onCompleted()
    }

    private inline fun updateSettings(crossinline action: suspend () -> Unit) {
        viewModelScope.launch { action() }
    }

    fun updateImportGroupByDirectory(enabled: Boolean) = updateSettings {
        bookManagementStore.updateImportGroupByDirectory(enabled)
    }

    fun updateImportSortBy(sortBy: ImportSortBy) = updateSettings {
        bookManagementStore.updateImportSortBy(sortBy)
    }

    fun updateImportSortOrder(order: ImportSortOrder) = updateSettings {
        bookManagementStore.updateImportSortOrder(order)
    }

    fun updateHideImportedBooks(enabled: Boolean) = updateSettings {
        bookManagementStore.updateHideImportedBooks(enabled)
    }

    fun addScanDirectory(uri: Uri, onPermissionRevoked: () -> Unit = {}) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            if (!SafDirectoryPermissions.takePersistableReadPermission(app, uri)) {
                onPermissionRevoked()
                return@launch
            }
            val uriString = uri.toString()
            val alreadyConfigured = uriString in bookManagementStore.settingsState.value.scanDirectories
            bookManagementStore.addScanDirectory(uriString)
            _persistedUris.value = SafDirectoryPermissions.queryPersistedReadUris(app)
            // Re-authorizing an already-saved folder leaves scanDirectories unchanged; invalidate cache and rescan.
            if (alreadyConfigured) {
                bookLibraryService.invalidateLocalScanCache()
                _refreshTrigger.update { it + 1 }
            }
        }
    }

    fun removeScanDirectory(path: String) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            SafDirectoryPermissions.releasePersistableReadPermission(app, path)
            bookManagementStore.removeScanDirectory(path)
            _persistedUris.value = SafDirectoryPermissions.queryPersistedReadUris(app)
        }
    }

    fun addCloudScanDirectory(directory: CloudScanDirectory) = updateSettings {
        bookManagementStore.addCloudScanDirectory(directory)
    }

    fun removeCloudScanDirectory(directoryId: String) = updateSettings {
        bookManagementStore.removeCloudScanDirectory(directoryId)
    }

    fun addExcludedDirectory(path: String) = updateSettings {
        bookManagementStore.addExcludedDirectory(path)
    }

    fun removeExcludedDirectory(path: String) = updateSettings {
        bookManagementStore.removeExcludedDirectory(path)
    }

    fun toggleExtension(ext: String) = updateSettings {
        bookManagementStore.toggleSupportedExtension(ext)
    }

    fun setMinFileSizeKb(sizeKb: Int) = updateSettings {
        bookManagementStore.updateMinFileSizeKb(sizeKb)
    }
}
