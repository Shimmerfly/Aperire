package com.dollchestra.aperire.data.parser

import java.nio.charset.Charset

/** 返回排除采样末尾不完整 UTF-8 字符后的有效字节长度。 */
internal fun trimIncompleteUtf8TrailingBytes(bytes: ByteArray, length: Int = bytes.size): Int {
    val size = length.coerceIn(0, bytes.size)
    var i = size - 1
    var continuationCount = 0
    while (i >= 0 && continuationCount < 3 && (bytes[i].toInt() and 0xC0) == 0x80) {
        continuationCount++
        i--
    }
    if (i >= 0) {
        val lead = bytes[i].toInt() and 0xFF
        val neededContinuations = when {
            (lead and 0xE0) == 0xC0 -> 1
            (lead and 0xF0) == 0xE0 -> 2
            (lead and 0xF8) == 0xF0 -> 3
            else -> 0
        }
        if (neededContinuations > 0 && continuationCount < neededContinuations) {
            return i
        }
    }
    return size
}

/**
 * RFC 3629 严格零分配 UTF-8 合法性校验（拦截过长编码、代理区 U+D800..U+DFFF 与超界码点）。
 * 用于快速放行 99%+ UTF-8 文档直走原生 String 构造，避开 CharsetDecoder 与 CharBuffer 二次分配。
 */
internal fun isValidUtf8(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset): Boolean {
    var i = offset
    val end = offset + length
    while (i < end) {
        val b0 = bytes[i].toInt()
        if (b0 >= 0) {
            i++
            continue
        }
        val u0 = b0 and 0xFF
        when {
            u0 in 0xC2..0xDF -> {
                if (i + 1 >= end || !isUtf8Continuation(bytes[i + 1])) return false
                i += 2
            }
            u0 in 0xE0..0xEF -> {
                if (!isValidUtf8ThreeByte(bytes, i, end, u0)) return false
                i += 3
            }
            u0 in 0xF0..0xF4 -> {
                if (!isValidUtf8FourByte(bytes, i, end, u0)) return false
                i += 4
            }
            else -> return false
        }
    }
    return true
}

private fun isUtf8Continuation(b: Byte): Boolean = (b.toInt() and 0xC0) == 0x80

private fun isValidUtf8ThreeByte(bytes: ByteArray, i: Int, end: Int, u0: Int): Boolean {
    if (i + 2 >= end) return false
    val u1 = bytes[i + 1].toInt() and 0xFF
    if ((u1 and 0xC0) != 0x80 || !isUtf8Continuation(bytes[i + 2])) return false
    return !(u0 == 0xE0 && u1 < 0xA0) && !(u0 == 0xED && u1 >= 0xA0)
}

private fun isValidUtf8FourByte(bytes: ByteArray, i: Int, end: Int, u0: Int): Boolean {
    if (i + 3 >= end) return false
    val u1 = bytes[i + 1].toInt() and 0xFF
    val validTail = (u1 and 0xC0) == 0x80 && isUtf8Continuation(bytes[i + 2]) && isUtf8Continuation(bytes[i + 3])
    if (!validTail) return false
    return !(u0 == 0xF0 && u1 < 0x90) && !(u0 == 0xF4 && u1 > 0x8F)
}

internal fun hasUtf8Bom(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset): Boolean =
    length >= 3 &&
        bytes[offset] == 0xEF.toByte() &&
        bytes[offset + 1] == 0xBB.toByte() &&
        bytes[offset + 2] == 0xBF.toByte()

internal val XML_ENCODING_DECL_REGEX = Regex("""<\?xml[^>]*?encoding\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

internal fun detectXmlDeclaredCharset(bytes: ByteArray, sampleLength: Int): Charset? {
    if (sampleLength <= 0) return null
    val header = String(bytes, 0, minOf(bytes.size, sampleLength), Charsets.ISO_8859_1)
    val declared = XML_ENCODING_DECL_REGEX.find(header)?.groupValues?.get(1)?.trim() ?: return null
    return runCatching { Charset.forName(declared) }.getOrNull()
}
