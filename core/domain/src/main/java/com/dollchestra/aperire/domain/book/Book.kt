package com.dollchestra.aperire.domain.book

import com.dollchestra.aperire.domain.library.COMPLETED_PROGRESS_THRESHOLD
import com.dollchestra.aperire.domain.library.RoamCoverColor
import com.dollchestra.aperire.domain.reader.ResolvedWritingLayout
import com.dollchestra.aperire.domain.reader.WritingMode
import java.util.Locale
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val tocJsonParser = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

@Serializable
enum class BookFormat(
    val extension: String,
    val displayName: String
) {
    TXT("txt", "TXT"),
    EPUB("epub", "EPUB"),
    MOBI("mobi", "MOBI"),
    AZW3("azw3", "AZW3"),
    AZW("azw", "AZW"),
    FB2("fb2", "FB2");

    val isArchiveBased: Boolean
        get() = this != TXT

    val isMobiFamily: Boolean
        get() = this == MOBI || this == AZW3 || this == AZW

    companion object {
        val DEFAULT_EXTENSIONS: Set<String> = entries.map { it.extension }.toSet()

        fun fromExtension(ext: String): BookFormat? {
            return entries.firstOrNull { it.extension.equals(ext, ignoreCase = true) }
        }

        fun isArchiveFormat(ext: String): Boolean {
            return fromExtension(ext)?.isArchiveBased == true
        }

        fun isMobiFormat(ext: String): Boolean {
            return fromExtension(ext)?.isMobiFamily == true
        }

        fun resolveExtension(fileName: String): String {
            val trimmed = fileName.trim()
            if (trimmed.endsWith(".fb2.zip", ignoreCase = true)) return FB2.extension
            return trimmed.substringAfterLast('.', "").lowercase(Locale.ROOT)
        }

        fun stripBookExtension(fileName: String): String {
            val trimmed = fileName.trim()
            if (trimmed.endsWith(".fb2.zip", ignoreCase = true)) {
                return trimmed.dropLast(".fb2.zip".length).ifBlank { trimmed }
            }
            val lastDot = trimmed.lastIndexOf('.')
            if (lastDot <= 0) return trimmed
            if (lastDot == trimmed.length - 1) return trimmed.dropLast(1).ifBlank { trimmed }
            val ext = trimmed.substring(lastDot + 1).lowercase(Locale.ROOT)
            return if (fromExtension(ext) != null) trimmed.substring(0, lastDot) else trimmed
        }
    }
}

@Serializable
data class BookIllustration(
    val path: String,
    val chapterIndex: Int,
    val chapterTitle: String = "",
    val alt: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val blockIndex: Int = 0
)

/**
 * 封面探测状态：与 [Book.coverPath] 协同维护严格不变量——仅 [READY] 持有非空相对路径，[UNPROBED] 与 [MISSING] 下 `coverPath` 恒为 `null`。
 */
enum class CoverProbeState {
    UNPROBED,
    READY,
    MISSING
}

enum class BookImportOrigin(val ruleValue: String) {
    Local("local"),
    WebDAV("webdav"),
    S3("s3"),
    GoogleDrive("google_drive"),
    OneDrive("onedrive"),
    OnlinePlugin("online_plugin");

    val isCloud: Boolean
        get() = this == WebDAV || this == S3 || this == GoogleDrive || this == OneDrive

    val isRemote: Boolean
        get() = this != Local

    companion object {
        fun fromRuleValue(raw: String): BookImportOrigin? {
            val cleaned = raw.trim().lowercase(Locale.ROOT)
            return entries.firstOrNull {
                it.ruleValue == cleaned || it.name.equals(cleaned, ignoreCase = true)
            }
        }
    }
}

@Serializable
enum class ShelfState {
    ON_SHELF,
    ARCHIVED
}

@Serializable
enum class BookSourceOrigin {
    LOCAL_SANDBOX,
    LOCAL_SAF,
    WEBDAV,
    S3,
    GOOGLE_DRIVE,
    ONEDRIVE,
    ONLINE_PLUGIN;

    val isLocal: Boolean
        get() = this == LOCAL_SANDBOX || this == LOCAL_SAF

    val isCloud: Boolean
        get() = this == WEBDAV || this == S3 || this == GOOGLE_DRIVE || this == ONEDRIVE

    val isRemote: Boolean
        get() = this == WEBDAV || this == S3 || this == GOOGLE_DRIVE || this == ONEDRIVE || this == ONLINE_PLUGIN

    fun toImportOrigin(): BookImportOrigin = when (this) {
        LOCAL_SANDBOX, LOCAL_SAF -> BookImportOrigin.Local
        WEBDAV -> BookImportOrigin.WebDAV
        S3 -> BookImportOrigin.S3
        GOOGLE_DRIVE -> BookImportOrigin.GoogleDrive
        ONEDRIVE -> BookImportOrigin.OneDrive
        ONLINE_PLUGIN -> BookImportOrigin.OnlinePlugin
    }

    companion object {
        fun inferFromUri(originUri: String?, isSandbox: Boolean = true): BookSourceOrigin {
            val uri = originUri?.trim().orEmpty()
            return when {
                uri.startsWith("webdav://", ignoreCase = true) -> WEBDAV
                uri.startsWith("s3://", ignoreCase = true) -> S3
                uri.startsWith("gdrive://", ignoreCase = true) -> GOOGLE_DRIVE
                uri.startsWith("onedrive://", ignoreCase = true) -> ONEDRIVE
                uri.startsWith("plugin://", ignoreCase = true) ||
                    uri.startsWith("ext://", ignoreCase = true) -> ONLINE_PLUGIN
                isSandbox -> LOCAL_SANDBOX
                else -> LOCAL_SAF
            }
        }
    }
}

enum class SourceAvailability {
    READY_LOCAL,
    REMOTE_AVAILABLE,
    MISSING_LOCAL,
    UNATTACHED
}

/**
 * 书籍当前挂载的阅读介质源（1:0..1 可插拔附件，生命周期与书目档案解耦）。
 */
data class BookSource(
    val bookId: Long = 0L,
    val originType: BookSourceOrigin = BookSourceOrigin.LOCAL_SANDBOX,
    val originUri: String? = null,
    val originDisplayPath: String? = null,
    val originMetaJson: String? = null,
    val localFileUri: String? = null,
    val originalFileName: String = "",
    val fileHash: String? = null,
    val fileSize: Long = 0L,
    val format: String? = null,
    val charset: String = DEFAULT_CHARSET,
    val fileLastModified: Long = 0L,
    val attachedAt: Long = 0L,
    val parserVersion: Int = 0,
) {
    val hasLocalFile: Boolean
        get() = !localFileUri.isNullOrBlank()

    val isRemoteOrigin: Boolean
        get() = originType.isRemote && !originUri.isNullOrBlank()

    val availability: SourceAvailability
        get() = when {
            hasLocalFile -> SourceAvailability.READY_LOCAL
            isRemoteOrigin -> SourceAvailability.REMOTE_AVAILABLE
            originType.isLocal -> SourceAvailability.MISSING_LOCAL
            else -> SourceAvailability.UNATTACHED
        }

    companion object {
        const val DEFAULT_CHARSET = "UTF-8"
    }
}

data class BookFingerprint(
    val bookId: Long = 0L,
    val fileHash: String,
    val fileSize: Long = 0L,
    val format: String? = null,
    val recordedAt: Long = 0L
)

data class BookTombstone(
    val bookUuid: String,
    val purgedAt: Long
)

@Serializable
data class CoverColorProfile(
    val version: Int = CURRENT_VERSION,
    val coverHash: String,
    val isThemeChromatic: Boolean,
    val themePrimaryArgb: Int? = null,
    val themeTertiaryArgb: Int? = null,
    val roamHueDegrees: Float,
    val roamSaturation: Float,
    val roamLightness: Float,
) {
    fun toRoamCoverColor(): RoamCoverColor = RoamCoverColor(
        hueDegrees = roamHueDegrees,
        saturation = roamSaturation,
        lightness = roamLightness,
    )

    fun encode(): String = profileJson.encodeToString(this)

    companion object {
        const val CURRENT_VERSION = 1

        @OptIn(ExperimentalSerializationApi::class)
        private val profileJson = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
            explicitNulls = false
        }

        fun decode(rawJson: String?): CoverColorProfile? {
            if (rawJson.isNullOrBlank()) return null
            return runCatching { profileJson.decodeFromString<CoverColorProfile>(rawJson) }.getOrNull()
        }
    }
}

/**
 * 书目档案核心聚合根实体（独立于本地物理文件生命周期的 SSOT）。
 */
data class Book(
    val id: Long = 0,
    val bookUuid: String = "",
    val shelfState: ShelfState = ShelfState.ON_SHELF,
    val shelfStateUpdatedAt: Long = 0L,
    val title: String,
    val author: String? = null,
    val authors: List<String> = BookMetadataSanitizer.splitCreators(author),
    val description: String? = null,
    val series: String? = null,
    val seriesPosition: Float? = null,
    val coverPath: String? = null,
    val coverHash: String? = null,
    val coverUpdatedAt: Long = 0L,
    val coverProbeState: CoverProbeState = CoverProbeState.UNPROBED,
    val coverColorProfile: CoverColorProfile? = null,
    val wordCount: Long = 0L,
    val totalChapters: Int = 0,
    val originalTitle: String? = null,
    val titleSort: String? = null,
    val authorSort: String? = null,
    val subtitle: String? = null,
    val illustrator: String? = null,
    val illustrators: List<String> = BookMetadataSanitizer.splitCreators(illustrator),
    val translator: String? = null,
    val translators: List<String> = BookMetadataSanitizer.splitCreators(translator),
    val extraCreators: List<BookCreator> = emptyList(),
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
    val primaryWritingMode: String? = null,
    val editedMetadataFields: Set<String> = emptySet(),
    val metadataUpdatedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val lastReadAt: Long = 0L,
    val source: BookSource? = null,
    val tocJson: String? = null,
    val illustrationsJson: String? = null
) {
    val isOnShelf: Boolean
        get() = shelfState == ShelfState.ON_SHELF

    val isArchived: Boolean
        get() = shelfState == ShelfState.ARCHIVED

    val sourceAvailability: SourceAvailability
        get() = source?.availability ?: SourceAvailability.UNATTACHED

    val hasLocalSource: Boolean
        get() = sourceAvailability == SourceAvailability.READY_LOCAL

    val hasRemoteSource: Boolean
        get() = source?.isRemoteOrigin == true

    val isOnlineStreamable: Boolean
        get() = isOnShelf &&
            source?.originType == BookSourceOrigin.ONLINE_PLUGIN &&
            !source.originUri.isNullOrBlank()

    val isReadable: Boolean
        get() = hasLocalSource || isOnlineStreamable

    val canExportEpub: Boolean
        get() = hasLocalSource || isOnlineStreamable

    val isMetadataUserEdited: Boolean
        get() = editedMetadataFields.isNotEmpty()

    val sourceUrls: List<String>
        get() = BookMetadataSanitizer.splitSourceUrls(sourceUrl)

    fun parseOnlineExtensionKey(): Pair<String, String>? {
        if (!isOnlineStreamable) return null
        val uri = source?.originUri?.trim().orEmpty()
        val body = when {
            uri.startsWith("ext://", ignoreCase = true) -> uri.substring(6)
            uri.startsWith("plugin://", ignoreCase = true) -> uri.substring(9)
            else -> return null
        }
        val segments = body.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        val extensionId = segments.firstOrNull() ?: return null
        val workId = when {
            segments.size >= 3 && segments[1].equals("work", ignoreCase = true) ->
                segments.drop(2).joinToString("/")
            segments.size >= 2 ->
                segments.drop(1).joinToString("/")
            else -> return null
        }
        if (workId.isEmpty()) return null
        return extensionId to workId
    }

    val fileUri: String
        get() = source?.localFileUri.orEmpty()

    val sourceUri: String?
        get() = source?.originUri

    val sourceDisplayPath: String?
        get() = source?.originDisplayPath

    val originalFileName: String
        get() = source?.originalFileName.orEmpty()

    val fileHash: String?
        get() = source?.fileHash

    val fileSize: Long
        get() = source?.fileSize ?: 0L

    val format: String
        get() = source?.format.orEmpty()

    val charset: String
        get() = source?.charset ?: BookSource.DEFAULT_CHARSET

    val fileLastModified: Long
        get() = source?.fileLastModified ?: 0L

    val tocTree: List<TocNode> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (!tocJson.isNullOrEmpty()) {
            try {
                tocJsonParser.decodeFromString<List<TocNode>>(tocJson)
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }
    }

    val illustrations: List<BookIllustration> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (!illustrationsJson.isNullOrEmpty()) {
            try {
                tocJsonParser.decodeFromString<List<BookIllustration>>(illustrationsJson)
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }
    }

    fun validCoverColorProfile(): CoverColorProfile? {
        if (coverPath.isNullOrBlank()) return null
        val hash = coverHash?.takeIf { it.isNotBlank() } ?: return null
        return coverColorProfile?.takeIf {
            it.version == CoverColorProfile.CURRENT_VERSION && it.coverHash == hash
        }
    }

    fun resolveWritingLayout(preference: WritingMode): ResolvedWritingLayout =
        ResolvedWritingLayout.resolve(
            preference = preference,
            bookPrimaryWritingMode = primaryWritingMode,
            bookPageProgressionDirection = pageProgressionDirection,
            bookLanguage = language
        )
}

/**
 * 书籍阅读进度双轨模型。
 *
 * - `resume*`：最后一次交互停留位置，用于下次打开时精确无缝续读；
 * - `read*`：实质连续阅读到达的最远进度，单调不减，用于书架与详情页完成度统计。
 */
data class ReadingProgress(
    val bookId: Long,
    val resumeChapterIndex: Int,
    val resumeCharOffset: Int,
    val resumeChapterProgress: Float = 0f,
    val resumeProgressPercent: Float,
    val readChapterIndex: Int = 0,
    val readCharOffset: Int = 0,
    val readChapterProgress: Float = 0f,
    val readProgressPercent: Float = 0f,
    val updatedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null
) {
    val isCompleted: Boolean
        get() = readProgressPercent >= COMPLETED_PROGRESS_THRESHOLD

    companion object {
        fun resolveCompletedAt(
            existingCompletedAt: Long?,
            readProgressPercent: Float,
            nowMillis: Long
        ): Long? {
            if (readProgressPercent < COMPLETED_PROGRESS_THRESHOLD) return null
            val existingValid = existingCompletedAt?.takeIf { it > 0L }
            return existingValid ?: nowMillis.takeIf { it > 0L }
        }
    }
}

/**
 * 校验在给定的目标章节下，是否应当以封面形式启动阅读（启用封面共享元素转场）。
 */
fun Book.isOpeningAsCover(chapterIndex: Int): Boolean {
    if (!hasLocalSource) return false
    if (chapterIndex != 0) return false
    if (coverProbeState == CoverProbeState.MISSING) return false
    if (coverPath != null) return true
    return BookFormat.isArchiveFormat(format)
}

/**
 * 将字节数物理换算为人类可读的大小文本（基于标准的二进制 1024 进位制）。
 * 覆盖 B、KB、MB、GB。
 */
fun Long.formatFileSize(decimals: Int = 1): String {
    if (this <= 0L) return "0 B"
    val format = "%.${decimals}f"
    return when {
        this < 1024L -> "$this B"
        this < 1024L * 1024L -> String.format(Locale.getDefault(), "$format KB", this / 1024.0)
        this < 1024L * 1024L * 1024L -> String.format(Locale.getDefault(), "$format MB", this / (1024.0 * 1024.0))
        else -> String.format(Locale.getDefault(), "$format GB", this / (1024.0 * 1024.0 * 1024.0))
    }
}

fun Book.resolveImportOrigin(): BookImportOrigin {
    source?.originType?.let { return it.toImportOrigin() }
    val uri = sourceUri?.trim().orEmpty()
    return when {
        uri.startsWith("webdav://", ignoreCase = true) -> BookImportOrigin.WebDAV
        uri.startsWith("s3://", ignoreCase = true) -> BookImportOrigin.S3
        uri.startsWith("gdrive://", ignoreCase = true) -> BookImportOrigin.GoogleDrive
        uri.startsWith("onedrive://", ignoreCase = true) -> BookImportOrigin.OneDrive
        uri.startsWith("plugin://", ignoreCase = true) ||
            uri.startsWith("ext://", ignoreCase = true) -> BookImportOrigin.OnlinePlugin
        else -> BookImportOrigin.Local
    }
}

/**
 * 从可读来源路径、原始来源 URI 或文件路径中提取书籍所属的上一级目录名称。
 * 优先解析 [Book.sourceDisplayPath]（适配 Google Drive 等不透明 fileId 来源），再回退至 SAF URI 与标准文件系统路径。
 */
fun Book.extractOriginalDirectoryName(): String? {
    val displayPath = sourceDisplayPath?.takeIf { it.isNotBlank() }
    if (displayPath != null) {
        return extractParentDirectoryName(displayPath)
    }
    val raw = sourceUri?.takeIf { it.isNotBlank() } ?: fileUri.takeIf { it.isNotBlank() } ?: return null
    return extractParentDirectoryName(raw)
}

/**
 * 提取本地书籍相对于扫描根目录的多级子目录段（用于上传云盘时保留目录结构）。
 *
 * 解析优先级：
 * 1. SAF `tree/.../document/...` URI：直接从文档 ID 剥离 `tree` 根前缀还原完整相对层级；
 * 2. 单文件 SAF / 本地路径：优先按 [scanDirectories] 最深前缀匹配还原多级路径，未命中则仅保留直接父目录 1 级；
 * 3. 云端来源或不透明 URI（如 `content://media/...`）：返回空列表，平铺上传至目标根目录。
 */
fun Book.extractLocalRelativeSubdirectories(
    scanDirectories: List<String> = emptyList()
): List<String> {
    if (resolveImportOrigin().isRemote) return emptyList()
    return extractLocalRelativeSubdirectories(
        sourceUri = sourceUri,
        scanDirectories = scanDirectories
    )
}

private val ILLEGAL_SUBDIR_CHARS = Regex("""[/\\:*?"<>|\r\n]""")
private val CLOUD_SOURCE_URI_PREFIXES = listOf("webdav://", "s3://", "gdrive://", "onedrive://")

fun extractLocalRelativeSubdirectories(
    sourceUri: String?,
    scanDirectories: List<String> = emptyList()
): List<String> {
    val raw = sourceUri?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
    if (CLOUD_SOURCE_URI_PREFIXES.any { raw.startsWith(it, ignoreCase = true) }) {
        return emptyList()
    }

    if (raw.startsWith("content://", ignoreCase = true)) {
        val withoutQuery = raw.substringBefore('?').substringBefore('#')
        val afterScheme = withoutQuery.substringAfter("://")
        if (afterScheme.startsWith("media/", ignoreCase = true)) return emptyList()

        val pathPart = afterScheme.substringAfter('/', "")
        val uriSegments = pathPart.split('/').filter { it.isNotEmpty() }

        // 1. SAF tree + document：自带扫描根与完整文档路径，精确提取多级相对子目录
        if (uriSegments.size >= 4 &&
            uriSegments[0].equals("tree", ignoreCase = true) &&
            uriSegments[2].equals("document", ignoreCase = true)
        ) {
            val treeDocId = decodePercentUtf8(uriSegments[1]).trimEnd('/')
            val fileDocId = decodePercentUtf8(uriSegments[3]).trimEnd('/')
            return extractRelativeDirsFromDocIds(rootDocId = treeDocId, fileDocId = fileDocId)
        }

        // 2. 单文件 SAF document：先尝试匹配已配置扫描目录根，未命中再回退保留 1 级直接父目录
        val fileDocId = extractSafDocumentId(raw)
        if (fileDocId != null) {
            val matchedDirs = matchDeepestScanDirectory(fileDocId, scanDirectories)
            if (matchedDirs != null) return matchedDirs
        }
    } else {
        val normalizedPath = stripFileScheme(raw)
        val matchedDirs = matchDeepestScanDirectory(normalizedPath, scanDirectories)
        if (matchedDirs != null) return matchedDirs
    }

    val directParent = extractParentDirectoryName(raw) ?: return emptyList()
    return sanitizeRelativeSubdirectorySegments(listOf(directParent))
}

private fun extractSafDocumentId(uriString: String): String? {
    val trimmed = uriString.trim()
    if (!trimmed.startsWith("content://", ignoreCase = true)) {
        return stripFileScheme(trimmed)
    }
    val withoutQuery = trimmed.substringBefore('?').substringBefore('#')
    val afterScheme = withoutQuery.substringAfter("://")
    if (afterScheme.startsWith("media/", ignoreCase = true)) return null
    val pathString = afterScheme.substringAfter('/', "")
    if (pathString.isEmpty()) return null
    val segments = pathString.split('/').filter { it.isNotEmpty() }
    val rawDocId = when {
        segments.size >= 4 && segments[0].equals("tree", ignoreCase = true) && segments[2].equals("document", ignoreCase = true) -> segments[3]
        segments.size >= 2 && segments[0].equals("tree", ignoreCase = true) -> segments[1]
        segments.size >= 2 && segments[0].equals("document", ignoreCase = true) -> segments[1]
        else -> return null
    }
    return decodePercentUtf8(rawDocId).trimEnd('/').takeIf { it.isNotEmpty() }
}

private fun stripFileScheme(raw: String): String = when {
    raw.startsWith("file://", ignoreCase = true) -> decodePercentUtf8(raw.substringAfter("://")).trimEnd('/')
    else -> decodePercentUtf8(raw).trimEnd('/')
}

private fun matchDeepestScanDirectory(
    fileDocId: String,
    scanDirectories: List<String>
): List<String>? {
    if (scanDirectories.isEmpty()) return null
    val normalizedRoots = scanDirectories
        .mapNotNull(::extractSafDocumentId)
        .filter { it.isNotEmpty() }
        .sortedByDescending { it.length }
    for (rootDocId in normalizedRoots) {
        if (fileDocId.startsWith("$rootDocId/", ignoreCase = true)) {
            return extractRelativeDirsFromDocIds(rootDocId = rootDocId, fileDocId = fileDocId)
        }
    }
    return null
}

private fun extractRelativeDirsFromDocIds(
    rootDocId: String,
    fileDocId: String
): List<String> {
    if (rootDocId.isEmpty() || !fileDocId.startsWith("$rootDocId/", ignoreCase = true)) {
        return emptyList()
    }
    val relativeFull = fileDocId.substring(rootDocId.length + 1)
    val parts = relativeFull.split('/').filter { it.isNotEmpty() }
    if (parts.size <= 1) return emptyList()
    return sanitizeRelativeSubdirectorySegments(parts.dropLast(1))
}

internal fun sanitizeRelativeSubdirectorySegments(rawSegments: List<String>): List<String> =
    rawSegments.mapNotNull { segment ->
        val cleaned = segment.replace(ILLEGAL_SUBDIR_CHARS, "_").trim()
        when {
            cleaned.isEmpty() || cleaned == "." || cleaned == ".." -> null
            else -> cleaned
        }
    }

/**
 * 提取云端导入书籍的可读远端目录路径（去除末段文件名）。
 * 优先使用 [Book.sourceDisplayPath]；WebDAV 存量记录无显示路径时回退解析 `webdav://` URI。
 */
fun Book.extractCloudDirectoryPath(): String? {
    val origin = resolveImportOrigin()
    if (!origin.isCloud) return null

    val rawPath = sourceDisplayPath?.trim()?.takeIf { it.isNotBlank() }
        ?: when (origin) {
            BookImportOrigin.WebDAV,
            BookImportOrigin.S3 -> {
                val stripped = sourceUri?.trim()?.substringAfter("://", "")?.trimStart('/')
                if (!stripped.isNullOrBlank()) "/${decodePercentUtf8(stripped)}" else null
            }
            BookImportOrigin.GoogleDrive,
            BookImportOrigin.OneDrive,
            BookImportOrigin.OnlinePlugin,
            BookImportOrigin.Local -> null
        }
        ?: return null

    val normalized = rawPath.replace('\\', '/').trim()
    val hasLeadingSlash = normalized.startsWith("/")
    val segments = normalized.split('/').map { it.trim() }.filter { it.isNotEmpty() }
    if (segments.isEmpty()) return if (hasLeadingSlash) "/" else null
    if (segments.size == 1) return if (hasLeadingSlash) "/" else null

    val parent = segments.dropLast(1).joinToString("/")
    return if (hasLeadingSlash) "/$parent" else parent
}

/**
 * RFC 3986 风格的 UTF-8 百分号解码：保留 '+' 原字符，遇到非法或截断的 '%' 序列时原样透传。
 */
fun decodePercentUtf8(input: String): String {
    if (!input.contains('%')) return input
    val length = input.length
    val result = StringBuilder(length)
    var byteBuffer: ByteArray? = null
    var i = 0
    while (i < length) {
        val ch = input[i]
        if (ch == '%' && i + 2 < length) {
            val hi = hexDigitValue(input[i + 1])
            val lo = hexDigitValue(input[i + 2])
            if (hi >= 0 && lo >= 0) {
                var byteCount = 0
                val buffer = byteBuffer ?: ByteArray(((length - i) / 3).coerceAtLeast(1)).also { byteBuffer = it }
                while (i + 2 < length && input[i] == '%') {
                    val h = hexDigitValue(input[i + 1])
                    val l = hexDigitValue(input[i + 2])
                    if (h < 0 || l < 0) break
                    buffer[byteCount++] = ((h shl 4) or l).toByte()
                    i += 3
                }
                result.append(String(buffer, 0, byteCount, Charsets.UTF_8))
                continue
            }
        }
        result.append(ch)
        i++
    }
    return result.toString()
}

private fun hexDigitValue(ch: Char): Int = when (ch) {
    in '0'..'9' -> ch - '0'
    in 'a'..'f' -> ch - 'a' + 10
    in 'A'..'F' -> ch - 'A' + 10
    else -> -1
}

internal fun extractParentDirectoryName(rawPath: String): String? {
    val trimmed = rawPath.trim()
    if (trimmed.isEmpty()) return null

    val decodedPath = when {
        trimmed.startsWith("content://", ignoreCase = true) -> {
            val withoutQuery = trimmed.substringBefore('?').substringBefore('#')
            val afterScheme = withoutQuery.substringAfter("://")
            val rawDocumentPart = when {
                afterScheme.contains("/document/") -> afterScheme.substringAfter("/document/")
                afterScheme.contains("/tree/") -> afterScheme.substringAfter("/tree/")
                else -> {
                    if (afterScheme.startsWith("media/", ignoreCase = true)) return null
                    afterScheme.substringAfter('/', "")
                }
            }
            decodePercentUtf8(rawDocumentPart)
        }
        trimmed.startsWith("file://", ignoreCase = true) -> {
            decodePercentUtf8(trimmed.substringAfter("://"))
        }
        trimmed.startsWith("webdav://", ignoreCase = true) -> {
            decodePercentUtf8(trimmed.substringAfter("://"))
        }
        trimmed.startsWith("gdrive://", ignoreCase = true) -> {
            return null
        }
        else -> {
            val withoutScheme = if (trimmed.contains("://")) {
                trimmed.substringAfter("://").substringAfter('/', "")
            } else {
                trimmed
            }
            decodePercentUtf8(withoutScheme)
        }
    }

    if (decodedPath.startsWith("media/", ignoreCase = true)) return null

    // 仅剥离位于首个 '/' 之前的 SAF 存储卷前缀（如 primary:、raw:、1234-5678:），保留目录名自身包含的 ':'。
    val firstSlash = decodedPath.indexOf('/')
    val colonIndex = decodedPath.indexOf(':')
    val cleaned = if (colonIndex >= 0 && (firstSlash == -1 || colonIndex < firstSlash)) {
        decodedPath.substring(colonIndex + 1)
    } else {
        decodedPath
    }

    val segments = cleaned.split('/').map { it.trim() }.filter { it.isNotEmpty() }
    return if (segments.size >= 2) {
        segments[segments.size - 2].takeIf { it.isNotBlank() }
    } else {
        null
    }
}
