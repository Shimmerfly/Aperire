package com.dollchestra.aperire.data.remote.sync

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import uniffi.aperire_core.AperireFfiException
import uniffi.aperire_core.FfiArchiveCoverEntry
import uniffi.aperire_core.readAperireArchiveBytesFfi
import uniffi.aperire_core.readAperireManifestBytesFfi
import uniffi.aperire_core.writeAperireArchiveBytesFfi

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

    data class ReadArchiveResult(
        val manifest: AperireBackupManifest?,
        val snapshotJson: String,
        val extractedCoverHashes: Set<String>
    )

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

    fun readManifest(inputStream: InputStream): AperireBackupManifest? {
        val raw = inputStream.use { it.readBytes() }
        val manifestJson = translateSyncError { readAperireManifestBytesFfi(raw) } ?: return null
        return SyncJson.decodeFromString(AperireBackupManifest.serializer(), manifestJson)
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
        val manifest = result.manifestJson?.let { jsonText ->
            runCatching {
                SyncJson.decodeFromString(AperireBackupManifest.serializer(), jsonText)
            }.getOrNull()
        }
        return ReadArchiveResult(
            manifest = manifest,
            snapshotJson = result.snapshotJson,
            extractedCoverHashes = result.extractedCoverHashes.toCollection(LinkedHashSet()),
        )
    }

    private inline fun <T> translateSyncError(block: () -> T): T = try {
        block()
    } catch (e: AperireFfiException.CorruptedContent) {
        throw IllegalArgumentException(e.detail, e)
    }
}
