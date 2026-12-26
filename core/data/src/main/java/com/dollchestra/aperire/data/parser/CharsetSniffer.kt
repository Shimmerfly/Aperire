package com.dollchestra.aperire.data.parser

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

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

/**
 * 面向非 UTF-8 存量电子书与纯文本的零依赖统计编码探测器。
 *
 * 在所有严格解码通过的候选编码中，按非 ASCII 字节单位归一化评分，
 * 区分 CJK 多字节（GB18030 / Big5 / Shift-JIS / EUC-JP / EUC-KR）、
 * 西里尔单字节（windows-1251 / KOI8-R）与西欧单字节（windows-1252），并拦截无意义损坏字节。
 */
internal object LegacyCharsetSniffer {

    private const val SCORE_WINDOW_BYTES = 8192
    private const val MIN_PLAUSIBLE_SCORE_PER_BYTE = 1.2
    private const val COMMON_RUSSIAN_LOWER = "оеаинтсрвлкм"
    private const val RUSSIAN_PUNCTUATION = "«»—–…№\u00A0“”„"
    private const val CP1252_TYPOGRAPHIC_PUNCT = "‘’“”–—…«»\u00A0°€£¥©®±·"
    private const val CP1252_COMMON_LETTERS =
        "éèêëàâäáãåçíìîïñóòôöõúùûüýÿßœæÉÈÊËÀÂÄÁÃÅÇÍÌÎÏÑÓÒÔÖÕÚÙÛÜÝŸŒÆ"

    private enum class CandidateKind {
        GB18030,
        SHIFT_JIS,
        BIG5,
        EUC_JP,
        EUC_KR,
        WINDOWS_1251,
        KOI8_R,
        WINDOWS_1252
    }

    private data class Candidate(val kind: CandidateKind, val charset: Charset)

    internal val CHARSET_GB18030: Charset by lazy {
        runCatching { Charset.forName("GB18030") }.getOrElse { Charset.forName("GBK") }
    }
    internal val CHARSET_SHIFT_JIS: Charset by lazy {
        runCatching { Charset.forName("Shift-JIS") }.getOrElse { Charset.forName("Windows-31J") }
    }

    private val candidates: List<Candidate> by lazy {
        listOfNotNull(
            Candidate(CandidateKind.GB18030, CHARSET_GB18030),
            Candidate(CandidateKind.SHIFT_JIS, CHARSET_SHIFT_JIS),
            runCatching { Candidate(CandidateKind.BIG5, Charset.forName("Big5")) }.getOrNull(),
            runCatching { Candidate(CandidateKind.EUC_JP, Charset.forName("EUC-JP")) }.getOrNull(),
            runCatching { Candidate(CandidateKind.EUC_KR, Charset.forName("EUC-KR")) }.getOrNull(),
            runCatching { Candidate(CandidateKind.WINDOWS_1251, Charset.forName("windows-1251")) }.getOrNull(),
            runCatching { Candidate(CandidateKind.KOI8_R, Charset.forName("KOI8-R")) }.getOrNull(),
            runCatching { Candidate(CandidateKind.WINDOWS_1252, Charset.forName("windows-1252")) }.getOrNull()
        )
    }

    private class ProbeWindow(
        val bytes: ByteArray,
        val effectiveLen: Int,
        val start: Int,
        val end: Int,
        val nonAsciiBytes: Int,
        val trimTrailing: Boolean,
        val requireFullStrictDecode: Boolean
    ) {
        val allowWindowTrim: Boolean get() = trimTrailing || end < effectiveLen
        val needsFullCheck: Boolean get() = requireFullStrictDecode && (start > 0 || end < effectiveLen)
    }

    /**
     * 探测非 UTF-8 字节流的归属编码；当所有候选均无法通过严格解码或未达到可信阈值时返回 `null`。
     */
    fun detect(
        bytes: ByteArray,
        length: Int = bytes.size,
        trimTrailing: Boolean = false,
        requireFullStrictDecode: Boolean = false
    ): Charset? {
        val effectiveLen = length.coerceIn(0, bytes.size)
        if (effectiveLen == 0) return null

        val firstNonAscii = findFirstNonAscii(bytes, effectiveLen)
        if (firstNonAscii < 0) return Charsets.UTF_8

        val winStart = (firstNonAscii - 64).coerceAtLeast(0)
        val winEnd = minOf(effectiveLen, winStart + SCORE_WINDOW_BYTES)
        val nonAsciiBytes = countNonAscii(bytes, winStart, winEnd)
        if (nonAsciiBytes == 0) return Charsets.UTF_8

        val window = ProbeWindow(bytes, effectiveLen, winStart, winEnd, nonAsciiBytes, trimTrailing, requireFullStrictDecode)
        var bestCharset: Charset? = null
        var bestScore = MIN_PLAUSIBLE_SCORE_PER_BYTE

        for (candidate in candidates) {
            val score = evaluateCandidate(candidate, window)
            if (score > bestScore) {
                bestScore = score
                bestCharset = candidate.charset
            }
        }
        return bestCharset
    }

    private fun evaluateCandidate(candidate: Candidate, window: ProbeWindow): Double {
        val decodedSample = tryDecodeStrict(
            window.bytes,
            candidate.charset,
            window.start,
            window.end - window.start,
            window.allowWindowTrim
        ) ?: return Double.NEGATIVE_INFINITY
        if (window.needsFullCheck &&
            tryDecodeStrict(window.bytes, candidate.charset, 0, window.effectiveLen, window.trimTrailing) == null
        ) {
            return Double.NEGATIVE_INFINITY
        }
        return scoreCandidate(candidate.kind, window.bytes, window.start, window.end, decodedSample, window.nonAsciiBytes)
    }

    internal fun tryDecodeStrict(
        raw: ByteArray,
        charset: Charset,
        offset: Int = 0,
        length: Int = raw.size - offset,
        trimTrailing: Boolean = false
    ): String? {
        if (length <= 0) return ""
        val maxTrim = if (trimTrailing) minOf(3, length - 1) else 0
        for (trim in 0..maxTrim) {
            try {
                val decoder = charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                return decoder.decode(ByteBuffer.wrap(raw, offset, length - trim)).toString()
            } catch (_: CharacterCodingException) {
            }
        }
        return null
    }

    private fun scoreCandidate(
        kind: CandidateKind,
        bytes: ByteArray,
        start: Int,
        end: Int,
        decoded: String,
        nonAsciiBytes: Int
    ): Double = when (kind) {
        CandidateKind.GB18030 -> scoreGb18030(bytes, start, end, nonAsciiBytes)
        CandidateKind.BIG5 -> scoreBig5(bytes, start, end, nonAsciiBytes)
        CandidateKind.SHIFT_JIS, CandidateKind.EUC_JP -> scoreJapanese(decoded, nonAsciiBytes)
        CandidateKind.EUC_KR -> scoreKorean(decoded, nonAsciiBytes)
        CandidateKind.WINDOWS_1251, CandidateKind.KOI8_R -> scoreCyrillic(decoded, nonAsciiBytes)
        CandidateKind.WINDOWS_1252 -> scoreWindows1252(decoded, nonAsciiBytes)
    }

    private fun scoreGb18030(bytes: ByteArray, start: Int, end: Int, nonAsciiBytes: Int): Double {
        var points = 0.0
        var i = start
        while (i < end) {
            val b0 = bytes[i].toInt() and 0xFF
            if (b0 < 0x80) {
                i++
            } else if (i + 1 >= end) {
                i = end
            } else {
                val b1 = bytes[i + 1].toInt() and 0xFF
                if (b1 in 0x30..0x39 && i + 3 < end) {
                    points += 2.0
                    i += 4
                } else {
                    points += when {
                        b0 in 0xB0..0xD7 && b1 in 0xA1..0xFE -> 9.2
                        b0 in 0xA1..0xA3 && b1 in 0xA1..0xFE -> 9.0
                        b0 in 0xD8..0xF7 && b1 in 0xA1..0xFE -> 2.0
                        else -> 1.0
                    }
                    i += 2
                }
            }
        }
        return points / nonAsciiBytes
    }

    private fun scoreBig5(bytes: ByteArray, start: Int, end: Int, nonAsciiBytes: Int): Double {
        var points = 0.0
        var hasBig5DistinctTrail = false
        var i = start
        while (i < end) {
            val b0 = bytes[i].toInt() and 0xFF
            if (b0 < 0x80) {
                i++
            } else if (i + 1 >= end) {
                i = end
            } else {
                val b1 = bytes[i + 1].toInt() and 0xFF
                val isLowTrail = b1 in 0x40..0x7E
                if (isLowTrail || b0 in 0xA4..0xAF) hasBig5DistinctTrail = true
                points += when {
                    b0 in 0xA4..0xC6 && (isLowTrail || b1 in 0xA1..0xFE) -> 9.0
                    b0 in 0xA1..0xA3 && (isLowTrail || b1 in 0xA1..0xFE) -> 8.8
                    b0 in 0xC9..0xF9 && (isLowTrail || b1 in 0xA1..0xFE) -> 2.0
                    else -> 0.5
                }
                i += 2
            }
        }
        if (hasBig5DistinctTrail) points += 0.3 * nonAsciiBytes
        return points / nonAsciiBytes
    }

    private fun scoreJapanese(decoded: String, nonAsciiBytes: Int): Double {
        var points = 0.0
        var kanaCount = 0
        for (c in decoded) {
            val code = c.code
            if (code < 0x80) continue
            points += when (code) {
                in 0x3040..0x309F, in 0x30A0..0x30FF -> {
                    kanaCount++
                    11.0
                }
                in 0x3000..0x303F, in 0xFF01..0xFF60 -> 9.0
                in 0x4E00..0x9FFF -> 7.0
                in 0xFF61..0xFF9F -> {
                    kanaCount++
                    2.5
                }
                else -> -4.0
            }
        }
        if (kanaCount > 0) points += kanaCount * 0.5
        return points / nonAsciiBytes
    }

    private fun scoreKorean(decoded: String, nonAsciiBytes: Int): Double {
        var points = 0.0
        var hangulCount = 0
        for (c in decoded) {
            val code = c.code
            if (code < 0x80) continue
            points += when (code) {
                in 0xAC00..0xD7AF -> {
                    hangulCount++
                    11.0
                }
                in 0x3000..0x303F, in 0xFF01..0xFF60 -> 8.0
                in 0x4E00..0x9FFF -> 5.0
                else -> -4.0
            }
        }
        if (hangulCount == 0) return -1.0
        return points / nonAsciiBytes
    }

    private fun scoreCyrillic(decoded: String, nonAsciiBytes: Int): Double {
        var points = 0.0
        var cyrillicLetterCount = 0
        for (i in decoded.indices) {
            val c = decoded[i]
            val code = c.code
            if (code >= 0x80) {
                val isLower = isCyrillicLower(c)
                val isUpper = isCyrillicUpper(c)
                if (isLower || isUpper) cyrillicLetterCount++
                points += when {
                    (isLower || isUpper) && isAdjacentToAsciiLetter(decoded, i) -> -5.0
                    c in COMMON_RUSSIAN_LOWER -> 5.2
                    isLower -> 4.2
                    isUpper -> 1.0
                    c in RUSSIAN_PUNCTUATION -> 2.5
                    code in 0x2500..0x259F -> -8.0
                    else -> -6.0
                }
            }
        }
        if (cyrillicLetterCount == 0 || (nonAsciiBytes >= 2 && cyrillicLetterCount < 2)) return -1.0
        return points / nonAsciiBytes
    }

    private fun isCyrillicLower(c: Char): Boolean = c in '\u0430'..'\u045F' || c == '\u0491'

    private fun isCyrillicUpper(c: Char): Boolean = c in '\u0400'..'\u042F' || c == '\u0490'

    private fun scoreWindows1252(decoded: String, nonAsciiBytes: Int): Double {
        var points = 0.0
        var nonAsciiLetterRun = 0
        for (i in decoded.indices) {
            val c = decoded[i]
            if (c.code < 0x80) {
                if (isDisallowedControlChar(c)) points -= 10.0
                nonAsciiLetterRun = 0
            } else if (c in CP1252_TYPOGRAPHIC_PUNCT) {
                points += 4.2
                nonAsciiLetterRun = 0
            } else if (c in CP1252_COMMON_LETTERS) {
                nonAsciiLetterRun++
                points += when {
                    nonAsciiLetterRun >= 3 -> -4.0
                    isAdjacentToAsciiLetter(decoded, i) -> 4.8
                    else -> 3.4
                }
            } else if (c.isLetter()) {
                nonAsciiLetterRun++
                points += if (nonAsciiLetterRun >= 2) -4.0 else -0.5
            } else {
                nonAsciiLetterRun = 0
                points -= 3.0
            }
        }
        return points / nonAsciiBytes
    }

    private fun isDisallowedControlChar(c: Char): Boolean =
        c.code < 0x20 && c != '\t' && c != '\n' && c != '\r'

    private fun isAsciiLetter(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'

    private fun isAdjacentToAsciiLetter(text: String, index: Int): Boolean {
        val prevIsAscii = index > 0 && isAsciiLetter(text[index - 1])
        val nextIsAscii = index + 1 < text.length && isAsciiLetter(text[index + 1])
        return prevIsAscii || nextIsAscii
    }

    private fun findFirstNonAscii(bytes: ByteArray, length: Int): Int {
        for (i in 0 until length) {
            if ((bytes[i].toInt() and 0x80) != 0) return i
        }
        return -1
    }

    private fun countNonAscii(bytes: ByteArray, start: Int, end: Int): Int {
        var count = 0
        for (i in start until end) {
            if ((bytes[i].toInt() and 0x80) != 0) count++
        }
        return count
    }
}
