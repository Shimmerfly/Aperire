package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.system.CloudServiceType
import kotlinx.serialization.Serializable

enum class ImportSortBy {
    Name,
    Date,
    Size,
}

enum class ImportSortOrder {
    Ascending,
    Descending,
}

@Serializable
enum class ImportSourceFilter {
    All,
    Local,
    WebDAV,
    S3,
    GoogleDrive,
    OneDrive,
}

@Serializable
data class CloudScanDirectory(
    val id: String,
    val serviceType: CloudServiceType,
    val remotePathOrId: String,
    val displayName: String,
    val displayPath: String,
)

data class FileSizeOption(
    val sizeKb: Int,
) {
    companion object {
        val PRESETS = listOf(
            FileSizeOption(0),
            FileSizeOption(20),
            FileSizeOption(50),
            FileSizeOption(100),
            FileSizeOption(500),
            FileSizeOption(1024),
        )
        val PRESET_SIZES_KB: List<Int> = PRESETS.map { it.sizeKb }
    }
}

enum class DiscoverTabVisibility {
    Auto,
    AlwaysShow,
    AlwaysHide,
}

@Serializable
data class BookManagementSettings(
    val scanDirectories: List<String> = emptyList(),
    val cloudScanDirectories: List<CloudScanDirectory> = emptyList(),
    val excludedDirectories: List<String> = emptyList(),
    val supportedExtensions: Set<String> = BookFormat.DEFAULT_EXTENSIONS,
    val minFileSizeKb: Int = 0,
    val autoSyncOnLaunch: Boolean = true,
    val importGroupByDirectory: Boolean = true,
    val importSortBy: ImportSortBy = ImportSortBy.Name,
    val importSortOrder: ImportSortOrder = ImportSortOrder.Ascending,
    val hideImportedBooks: Boolean = false,
    val discoverTabVisibility: DiscoverTabVisibility = DiscoverTabVisibility.Auto,
) {
    fun withoutDeviceLocalPaths(): BookManagementSettings = copy(
        scanDirectories = emptyList(),
        excludedDirectories = emptyList(),
    )

    fun withoutDirectoryBindings(): BookManagementSettings = copy(
        scanDirectories = emptyList(),
        cloudScanDirectories = emptyList(),
        excludedDirectories = emptyList(),
    )

    companion object {
        val DEFAULT = BookManagementSettings()
    }
}
