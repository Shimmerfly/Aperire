package com.dollchestra.aperire.data.remote.sync

import android.os.ParcelFileDescriptor
import com.dollchestra.aperire.data.parser.BookArchiveOpener
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipInputStream
import uniffi.aperire_core.AperireFfiException
import uniffi.aperire_core.FfiArchiveCoverEntry
import uniffi.aperire_core.FfiArchiveCoverFileRef
import uniffi.aperire_core.readAperireArchiveBytesFfi
import uniffi.aperire_core.readAperireArchiveFdFfi
import uniffi.aperire_core.readAperireArchiveFileFfi
import uniffi.aperire_core.readAperireManifestFdFfi
import uniffi.aperire_core.readAperireManifestFileFfi
import uniffi.aperire_core.writeAperireArchiveBytesFfi
import uniffi.aperire_core.writeAperireArchiveFileFfi

/**
 * `.aperire` 备份归档容器（标准 ZIP）流式读写器，底层压缩/校验与安全防线由 Rust `aperire-sync` 承担：
 * - `manifest.json`（DEFLATED，恢复前毫秒级摘要预检）
 * - `snapshot.json`（DEFLATED，全量业务快照）
 * - `covers/{coverHash}.webp`（STORED，免二次压缩，严格防御路径穿越）
 */
object AperireArchiveIO {
    const val ARCHIVE_EXTENSION = ".aperire"
    const val ARCHIVE_MIME_TYPE = "application/zip"
    const val MANIFEST_ENTRY = "manifest.json"
    const val SNAPSHOT_ENTRY = "snapshot.json"
    const val COVERS_PREFIX = "covers/"
    private const val MAX_JSON_ENTRY_BYTES = 32 * 1024 * 1024
    private const val MAX_ARCHIVE_ENTRIES = 10_000
    private const val STREAM_BUFFER_BYTES = 16 * 1024

    data class ReadArchiveResult(
        val manifest: AperireBackupManifest?,
        val snapshotJson: String,
        val extractedCoverHashes: Set<String>
    )

    fun writeArchiveToFile(
        outputFile: File,
        manifest: AperireBackupManifest,
        snapshotJson: String,
        coverFiles: Map<String, File> = emptyMap(),
        inlineCovers: Map<String, ByteArray> = emptyMap(),
    ) {
        val manifestJson = SyncJson.encodeToString(AperireBackupManifest.serializer(), manifest)
        val fileRefs = coverFiles.entries.map { (hash, file) ->
            FfiArchiveCoverFileRef(coverHash = hash, filePath = file.absolutePath)
        }
        val inlineEntries = inlineCovers.entries.map { (hash, bytes) ->
            FfiArchiveCoverEntry(coverHash = hash, bytes = bytes)
        }
        translateSyncError {
            writeAperireArchiveFileFfi(
                outputPath = outputFile.absolutePath,
                manifestJson = manifestJson,
                snapshotJson = snapshotJson,
                coverFiles = fileRefs,
                inlineCovers = inlineEntries,
            )
        }
    }

    fun writeArchive(
        outputStream: OutputStream,
        manifest: AperireBackupManifest,
        snapshotJson: String,
        covers: Map<String, ByteArray>
    ) {
        val manifestJson = SyncJson.encodeToString(AperireBackupManifest.serializer(), manifest)
        val coverEntries = covers.entries.map { (hash, bytes) ->
            FfiArchiveCoverEntry(coverHash = hash, bytes = bytes)
        }
        val archiveBytes = translateSyncError {
            writeAperireArchiveBytesFfi(
                manifestJson = manifestJson,
                snapshotJson = snapshotJson,
                covers = coverEntries,
            )
        }
        outputStream.write(archiveBytes)
        outputStream.flush()
    }

    fun readManifest(file: File): AperireBackupManifest? {
        val manifestJson = translateSyncError { readAperireManifestFileFfi(file.absolutePath) } ?: return null
        return SyncJson.decodeFromString(AperireBackupManifest.serializer(), manifestJson)
    }

    fun readManifest(pfd: ParcelFileDescriptor, cacheDir: File? = null): AperireBackupManifest? {
        if (BookArchiveOpener.isSeekablePfd(pfd)) {
            val dupFd = runCatching { pfd.dup().detachFd() }.getOrNull()
            if (dupFd != null && dupFd >= 0) {
                val manifestJson = translateSyncError { readAperireManifestFdFfi(dupFd) } ?: return null
                return SyncJson.decodeFromString(AperireBackupManifest.serializer(), manifestJson)
            }
        }
        val spooled = BookArchiveOpener.spoolPfdToTempFile(pfd, "aperire", cacheDir)
        return try {
            readManifest(spooled)
        } finally {
            spooled.delete()
        }
    }

    fun readManifest(inputStream: InputStream): AperireBackupManifest? {
        var entryCount = 0
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > MAX_ARCHIVE_ENTRIES) {
                    throw IllegalArgumentException("Invalid .aperire archive: exceeds maximum entry count")
                }
                if (!entry.isDirectory && entry.name == MANIFEST_ENTRY) {
                    val text = readBoundedUtf8Entry(zis)
                    return SyncJson.decodeFromString(AperireBackupManifest.serializer(), text)
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return null
    }

    private fun readBoundedUtf8Entry(zis: ZipInputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        var total = 0
        while (true) {
            val read = zis.read(buffer)
            if (read <= 0) break
            total += read
            if (total > MAX_JSON_ENTRY_BYTES) {
                throw IllegalArgumentException("Archive entry exceeds maximum allowed size")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray().toString(Charsets.UTF_8)
    }

    fun readArchive(
        file: File,
        extractCovers: Boolean,
        coversDir: File,
    ): ReadArchiveResult {
        val result = translateSyncError {
            readAperireArchiveFileFfi(
                path = file.absolutePath,
                extractCovers = extractCovers,
                coversDir = coversDir.absolutePath,
            )
        }
        return toReadArchiveResult(result.manifestJson, result.snapshotJson, result.extractedCoverHashes)
    }

    fun readArchive(
        pfd: ParcelFileDescriptor,
        extractCovers: Boolean,
        coversDir: File,
        cacheDir: File? = null,
    ): ReadArchiveResult {
        if (BookArchiveOpener.isSeekablePfd(pfd)) {
            val dupFd = runCatching { pfd.dup().detachFd() }.getOrNull()
            if (dupFd != null && dupFd >= 0) {
                val result = translateSyncError {
                    readAperireArchiveFdFfi(
                        fd = dupFd,
                        extractCovers = extractCovers,
                        coversDir = coversDir.absolutePath,
                    )
                }
                return toReadArchiveResult(result.manifestJson, result.snapshotJson, result.extractedCoverHashes)
            }
        }
        val spooled = BookArchiveOpener.spoolPfdToTempFile(pfd, "aperire", cacheDir)
        return try {
            readArchive(spooled, extractCovers, coversDir)
        } finally {
            spooled.delete()
        }
    }

    fun readArchive(
        inputStream: InputStream,
        extractCovers: Boolean,
        coversDir: File
    ): ReadArchiveResult {
        val raw = inputStream.use { it.readBytes() }
        val result = translateSyncError {
            readAperireArchiveBytesFfi(
                archiveBytes = raw,
                extractCovers = extractCovers,
                coversDir = coversDir.absolutePath,
            )
        }
        return toReadArchiveResult(result.manifestJson, result.snapshotJson, result.extractedCoverHashes)
    }

    private fun toReadArchiveResult(
        manifestJson: String?,
        snapshotJson: String,
        extractedCoverHashes: List<String>,
    ): ReadArchiveResult {
        val manifest = manifestJson?.let { jsonText ->
            runCatching {
                SyncJson.decodeFromString(AperireBackupManifest.serializer(), jsonText)
            }.getOrNull()
        }
        return ReadArchiveResult(
            manifest = manifest,
            snapshotJson = snapshotJson,
            extractedCoverHashes = extractedCoverHashes.toCollection(LinkedHashSet()),
        )
    }

    private inline fun <T> translateSyncError(block: () -> T): T = try {
        block()
    } catch (e: AperireFfiException.CorruptedContent) {
        throw IllegalArgumentException(e.detail, e)
    }
}
