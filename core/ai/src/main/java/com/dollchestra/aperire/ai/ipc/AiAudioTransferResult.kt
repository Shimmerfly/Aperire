package com.dollchestra.aperire.ai.ipc

import android.os.Parcel
import android.os.Parcelable
import android.os.SharedMemory
import android.system.OsConstants
import androidx.core.os.ParcelCompat

/**
 * 跨进程 PCM16 音频传输载体。
 *
 * 小于 [INLINE_THRESHOLD_BYTES] 的短语音直接内联过 Binder，大段音频写入只读 [SharedMemory]（ashmem）
 * 以突破 Android 全局 1 MB Binder 事务缓冲区上限；接收端读取后立即释放映射与文件描述符。
 */
class AiAudioTransferResult(
    val sampleRateHz: Int,
    val channelCount: Int,
    val byteLength: Int,
    private val inlineBytes: ByteArray?,
    private val sharedMemory: SharedMemory?,
    val errorMessage: String?,
) : Parcelable {

    val isSuccess: Boolean
        get() = errorMessage == null && sampleRateHz > 0 && byteLength >= 0

    fun readBytesAndClose(): ByteArray {
        val inline = inlineBytes
        if (inline != null) {
            return if (inline.size == byteLength) inline else inline.copyOf(byteLength.coerceAtMost(inline.size))
        }
        val memory = sharedMemory ?: return ByteArray(0)
        try {
            if (byteLength <= 0) return ByteArray(0)
            val buffer = memory.mapReadOnly()
            try {
                val out = ByteArray(byteLength.coerceAtMost(buffer.remaining()))
                buffer.get(out)
                return out
            } finally {
                SharedMemory.unmap(buffer)
            }
        } finally {
            memory.close()
        }
    }

    fun close() {
        sharedMemory?.close()
    }

    override fun describeContents(): Int =
        if (sharedMemory != null) Parcelable.CONTENTS_FILE_DESCRIPTOR else 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeInt(sampleRateHz)
        dest.writeInt(channelCount)
        dest.writeInt(byteLength)
        dest.writeByteArray(inlineBytes)
        dest.writeParcelable(sharedMemory, flags)
        dest.writeString(errorMessage)
    }

    companion object {
        const val INLINE_THRESHOLD_BYTES = 64 * 1024
        private const val SHARED_MEMORY_NAME = "aperire_ai_tts_pcm"

        fun fromPcm16(
            bytes: ByteArray,
            sampleRateHz: Int,
            channelCount: Int = 1,
            preferSharedMemory: Boolean = bytes.size > INLINE_THRESHOLD_BYTES,
        ): AiAudioTransferResult {
            if (bytes.isEmpty() || !preferSharedMemory) {
                return AiAudioTransferResult(
                    sampleRateHz = sampleRateHz,
                    channelCount = channelCount,
                    byteLength = bytes.size,
                    inlineBytes = bytes,
                    sharedMemory = null,
                    errorMessage = null,
                )
            }
            val memory = createReadOnlySharedMemory(bytes)
            if (memory != null) {
                return AiAudioTransferResult(
                    sampleRateHz = sampleRateHz,
                    channelCount = channelCount,
                    byteLength = bytes.size,
                    inlineBytes = null,
                    sharedMemory = memory,
                    errorMessage = null,
                )
            }
            return AiAudioTransferResult(
                sampleRateHz = sampleRateHz,
                channelCount = channelCount,
                byteLength = bytes.size,
                inlineBytes = bytes,
                sharedMemory = null,
                errorMessage = null,
            )
        }

        fun failure(message: String): AiAudioTransferResult = AiAudioTransferResult(
            sampleRateHz = 0,
            channelCount = 0,
            byteLength = 0,
            inlineBytes = null,
            sharedMemory = null,
            errorMessage = message.ifBlank { "AI synthesis failed" },
        )

        private fun createReadOnlySharedMemory(bytes: ByteArray): SharedMemory? = runCatching {
            val memory = SharedMemory.create(SHARED_MEMORY_NAME, bytes.size)
            var protectedReady = false
            try {
                val buffer = memory.mapReadWrite()
                try {
                    buffer.put(bytes)
                } finally {
                    SharedMemory.unmap(buffer)
                }
                memory.setProtect(OsConstants.PROT_READ)
                protectedReady = true
                memory
            } finally {
                if (!protectedReady) {
                    memory.close()
                }
            }
        }.getOrNull()

        @JvmField
        val CREATOR: Parcelable.Creator<AiAudioTransferResult> =
            object : Parcelable.Creator<AiAudioTransferResult> {
                override fun createFromParcel(source: Parcel): AiAudioTransferResult =
                    AiAudioTransferResult(
                        sampleRateHz = source.readInt(),
                        channelCount = source.readInt(),
                        byteLength = source.readInt(),
                        inlineBytes = source.createByteArray(),
                        sharedMemory = ParcelCompat.readParcelable(
                            source,
                            SharedMemory::class.java.classLoader,
                            SharedMemory::class.java,
                        ),
                        errorMessage = source.readString(),
                    )

                override fun newArray(size: Int): Array<AiAudioTransferResult?> = arrayOfNulls(size)
            }
    }
}
