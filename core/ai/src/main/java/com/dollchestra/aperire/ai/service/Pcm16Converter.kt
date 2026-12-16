package com.dollchestra.aperire.ai.service

import kotlin.math.roundToInt

/**
 * 将 Sherpa-ONNX 归一化的浮点波形（`[-1f, 1f]`）编码为 Little-Endian PCM16 字节流。
 */
internal object Pcm16Converter {

    private const val MAX_PCM16_POSITIVE = 32767f
    private const val MIN_PCM16 = -32768
    private const val MAX_PCM16 = 32767
    private const val BYTE_MASK = 0xFF
    private const val HIGH_BYTE_SHIFT = 8

    fun floatToPcm16Le(samples: FloatArray): ByteArray {
        if (samples.isEmpty()) return ByteArray(0)
        val out = ByteArray(samples.size * 2)
        var outIndex = 0
        for (sample in samples) {
            val clamped = if (sample.isNaN()) {
                0f
            } else {
                sample.coerceIn(-1f, 1f)
            }
            val scaled = (clamped * MAX_PCM16_POSITIVE).roundToInt().coerceIn(MIN_PCM16, MAX_PCM16)
            out[outIndex++] = (scaled and BYTE_MASK).toByte()
            out[outIndex++] = ((scaled shr HIGH_BYTE_SHIFT) and BYTE_MASK).toByte()
        }
        return out
    }
}
