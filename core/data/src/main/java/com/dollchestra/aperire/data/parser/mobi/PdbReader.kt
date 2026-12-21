package com.dollchestra.aperire.data.parser.mobi

import android.content.Context
import android.os.ParcelFileDescriptor
import com.dollchestra.aperire.data.storage.BookStorageHelper
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.SeekableByteChannel

internal class PdbFormatException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * 线程安全的 PalmDB (PDB) 随机访问容器读取器。
 *
 * 通过 [SeekableByteChannel] 统一兼容本地沙盒文件、SAF [ParcelFileDescriptor] 及纯内存单元测试字节数组；
 * 仅在打开时解析 78 字节文件头与记录偏移表，具体记录按需随机定位读取。
 */
internal class PdbReader private constructor(
    private val channel: SeekableByteChannel,
    private val fileLength: Long,
    private val pfdStreamToClose: ParcelFileDescriptor.AutoCloseInputStream? = null,
    val sourceUri: String = ""
) : AutoCloseable {

    private val ioLock = Any()

    @Volatile
    private var isClosed = false

    val name: String
    val recordCount: Int
    private val recordOffsets: LongArray

    init {
        if (fileLength < PDB_HEADER_SIZE) {
            throw PdbFormatException("File too small to be a valid PalmDB container ($fileLength bytes)")
        }
        val header = readRangeLocked(0L, PDB_HEADER_SIZE)
        name = readNullTerminatedAscii(header, 0, 32)
        recordCount = readU16BE(header, 76)

        if (recordCount <= 0) {
            throw PdbFormatException("PalmDB contains no records")
        }
        val tableSize = recordCount * RECORD_ENTRY_SIZE
        if (PDB_HEADER_SIZE.toLong() + tableSize > fileLength) {
            throw PdbFormatException("PalmDB record table exceeds file length")
        }

        val table = readRangeLocked(PDB_HEADER_SIZE.toLong(), tableSize)
        val offsets = LongArray(recordCount)
        for (i in 0 until recordCount) {
            val offset = readU32BE(table, i * RECORD_ENTRY_SIZE)
            if (offset > fileLength) {
                throw PdbFormatException("PalmDB record $i offset $offset exceeds file length $fileLength")
            }
            offsets[i] = offset
        }
        recordOffsets = offsets
    }

    fun readRecord(index: Int): ByteArray {
        checkNotClosed()
        if (index !in 0 until recordCount) {
            throw IndexOutOfBoundsException("PDB record index $index out of bounds (count=$recordCount)")
        }
        val start = recordOffsets[index]
        val end = if (index + 1 < recordCount) recordOffsets[index + 1] else fileLength
        val length = (end - start).coerceAtLeast(0L)
        if (length == 0L) return ByteArray(0)
        if (length > MAX_RECORD_BYTES) {
            throw PdbFormatException("PDB record $index size $length exceeds limit $MAX_RECORD_BYTES")
        }
        return synchronized(ioLock) {
            checkNotClosed()
            readRangeLocked(start, length.toInt())
        }
    }

    fun readRecordPrefix(index: Int, maxBytes: Int): ByteArray {
        checkNotClosed()
        if (index !in 0 until recordCount || maxBytes <= 0) return ByteArray(0)
        val start = recordOffsets[index]
        val end = if (index + 1 < recordCount) recordOffsets[index + 1] else fileLength
        val available = (end - start).coerceAtLeast(0L)
        val length = minOf(available, maxBytes.toLong()).toInt()
        if (length <= 0) return ByteArray(0)
        return synchronized(ioLock) {
            checkNotClosed()
            readRangeLocked(start, length)
        }
    }

    override fun close() {
        synchronized(ioLock) {
            if (isClosed) return
            isClosed = true
        }
        synchronized(ioLock) {
            if (pfdStreamToClose != null) pfdStreamToClose.close() else channel.close()
        }
    }

    private fun checkNotClosed() {
        check(!isClosed) { "PdbReader is closed" }
    }

    private fun readRangeLocked(offset: Long, length: Int): ByteArray {
        if (length <= 0) return ByteArray(0)
        val buffer = ByteArray(length)
        val byteBuffer = ByteBuffer.wrap(buffer)
        if (channel is FileChannel) {
            var pos = offset
            while (byteBuffer.hasRemaining()) {
                val read = channel.read(byteBuffer, pos)
                if (read <= 0) break
                pos += read
            }
        } else {
            channel.position(offset)
            while (byteBuffer.hasRemaining()) {
                val read = channel.read(byteBuffer)
                if (read <= 0) break
            }
        }
        return if (byteBuffer.position() < length) buffer.copyOf(byteBuffer.position()) else buffer
    }

    companion object {
        private const val PDB_HEADER_SIZE = 78
        private const val RECORD_ENTRY_SIZE = 8
        private const val MAX_RECORD_BYTES = 32 * 1024 * 1024

        fun open(file: File): PdbReader {
            val channel = FileInputStream(file).channel
            return try {
                PdbReader(channel = channel, fileLength = channel.size(), sourceUri = file.absolutePath)
            } catch (t: Throwable) {
                runCatching { channel.close() }
                throw t
            }
        }

        fun open(pfd: ParcelFileDescriptor, sourceUri: String = ""): PdbReader {
            val stream = ParcelFileDescriptor.AutoCloseInputStream(pfd)
            return try {
                val channel = stream.channel
                PdbReader(
                    channel = channel,
                    fileLength = channel.size(),
                    pfdStreamToClose = stream,
                    sourceUri = sourceUri
                )
            } catch (t: Throwable) {
                runCatching { stream.close() }
                throw t
            }
        }

        fun open(context: Context, fileUri: String): PdbReader {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, fileUri)
            return if (sandboxFile != null) {
                open(sandboxFile)
            } else {
                val pfd = BookStorageHelper.openFileDescriptor(context, fileUri)
                open(pfd, sourceUri = fileUri)
            }
        }

        fun openBytes(bytes: ByteArray, sourceUri: String = "memory://mobi"): PdbReader {
            return PdbReader(
                channel = ByteArraySeekableChannel(bytes),
                fileLength = bytes.size.toLong(),
                sourceUri = sourceUri
            )
        }
    }
}

private class ByteArraySeekableChannel(private val data: ByteArray) : SeekableByteChannel {
    private var pos = 0
    private var open = true

    override fun read(dst: ByteBuffer): Int {
        if (!open) throw IOException("Channel closed")
        if (pos >= data.size) return -1
        val count = minOf(dst.remaining(), data.size - pos)
        dst.put(data, pos, count)
        pos += count
        return count
    }

    override fun write(src: ByteBuffer): Int = throw UnsupportedOperationException("Read-only channel")
    override fun position(): Long = pos.toLong()
    override fun position(newPosition: Long): SeekableByteChannel {
        pos = newPosition.coerceIn(0L, data.size.toLong()).toInt()
        return this
    }
    override fun size(): Long = data.size.toLong()
    override fun truncate(size: Long): SeekableByteChannel = throw UnsupportedOperationException("Read-only channel")
    override fun isOpen(): Boolean = open
    override fun close() {
        open = false
    }
}
