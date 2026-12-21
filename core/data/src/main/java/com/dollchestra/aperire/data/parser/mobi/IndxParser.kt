package com.dollchestra.aperire.data.parser.mobi

import java.nio.charset.Charset

internal data class IndxEntry(
    val name: String,
    val tags: Map<Int, List<Int>>
)

internal data class IndxTable(
    val entries: List<IndxEntry>,
    val cncx: Map<Int, String>
)

/**
 * MOBI / KF8 通用 `INDX` 二进制索引表解析器。
 *
 * 支撑 KF8 的 `SKEL`（骨架）、`FRAG`（片段）、`NCX`（目录）以及 MOBI6 的 `NCX` 目录索引；
 * 支持多块 `CNCX` 字符串表按 `recordIdx * 0x10000 + offset` 寻址。
 */
internal object IndxParser {

    private data class TagxDef(
        val tagId: Int,
        val numValues: Int,
        val bitmask: Int,
        val isEof: Boolean
    )

    fun parse(pdb: PdbReader, headerRecordIndex: Int, fallbackCharset: Charset): IndxTable? {
        if (headerRecordIndex !in 0 until pdb.recordCount) return null
        val header = pdb.readRecord(headerRecordIndex)
        if (header.size < 52 || readAscii(header, 0, 4) != "INDX") return null

        val headerLen = readU32BE(header, 4).toInt()
        val dataRecordCount = readU32BE(header, 24).toInt().coerceAtLeast(0)
        val encoding = readU32BE(header, 28).toInt()
        val numCncx = readU32BE(header, 52).toInt().coerceAtLeast(0)

        val charset = when (encoding) {
            65001 -> Charsets.UTF_8
            1252 -> runCatching { Charset.forName("windows-1252") }.getOrElse { Charsets.ISO_8859_1 }
            else -> fallbackCharset
        }

        val (numControlBytes, tagDefs) = parseTagx(header, headerLen)
        val entries = ArrayList<IndxEntry>()

        for (i in 1..dataRecordCount) {
            val recIdx = headerRecordIndex + i
            if (recIdx >= pdb.recordCount) break
            val rec = pdb.readRecord(recIdx)
            parseDataRecord(rec, numControlBytes, tagDefs, charset, entries)
        }

        val cncx = LinkedHashMap<Int, String>()
        val cncxStart = headerRecordIndex + 1 + dataRecordCount
        for (i in 0 until numCncx) {
            val recIdx = cncxStart + i
            if (recIdx >= pdb.recordCount) break
            val rec = pdb.readRecord(recIdx)
            parseCncxRecord(rec, recordOrdinal = i, charset = charset, out = cncx)
        }

        return IndxTable(entries = entries, cncx = cncx)
    }

    private fun parseTagx(header: ByteArray, offset: Int): Pair<Int, List<TagxDef>> {
        if (offset < 0 || offset + 12 > header.size || readAscii(header, offset, 4) != "TAGX") {
            return Pair(0, emptyList())
        }
        val tagxLen = readU32BE(header, offset + 4).toInt()
        val numControlBytes = readU32BE(header, offset + 8).toInt().coerceAtLeast(0)
        val end = minOf(offset + tagxLen, header.size)
        val defs = ArrayList<TagxDef>()
        var pos = offset + 12
        while (pos + 4 <= end) {
            val tagId = header[pos].toInt() and 0xFF
            val numValues = header[pos + 1].toInt() and 0xFF
            val bitmask = header[pos + 2].toInt() and 0xFF
            val eof = (header[pos + 3].toInt() and 0xFF) == 1
            defs.add(TagxDef(tagId, numValues, bitmask, eof))
            pos += 4
        }
        return Pair(numControlBytes, defs)
    }

    private fun parseDataRecord(
        rec: ByteArray,
        numControlBytes: Int,
        tagDefs: List<TagxDef>,
        charset: Charset,
        out: MutableList<IndxEntry>
    ) {
        if (rec.size < 28 || readAscii(rec, 0, 4) != "INDX") return
        val idxtOffsetLong = readU32BE(rec, 20)
        val entryCountLong = readU32BE(rec, 24)
        if (idxtOffsetLong < 0L || idxtOffsetLong + 4L > rec.size.toLong()) return
        val idxtOffset = idxtOffsetLong.toInt()
        if (readAscii(rec, idxtOffset, 4) != "IDXT") return
        val maxEntries = (rec.size.toLong() - idxtOffsetLong - 4L) / 2L
        if (entryCountLong > maxEntries) return
        val entryCount = entryCountLong.toInt()

        val entryOffsets = IntArray(entryCount + 1)
        for (i in 0 until entryCount) {
            val ptr = idxtOffset + 4 + i * 2
            if (ptr + 2 > rec.size) return
            entryOffsets[i] = readU16BE(rec, ptr)
        }
        entryOffsets[entryCount] = idxtOffset

        for (i in 0 until entryCount) {
            val start = entryOffsets[i]
            if (start >= rec.size) continue
            val end = entryOffsets[i + 1].coerceIn(start, rec.size)
            if (start >= end) continue

            val labelLen = rec[start].toInt() and 0xFF
            val labelStart = start + 1
            val labelEnd = minOf(labelStart + labelLen, end)
            val label = String(rec, labelStart, labelEnd - labelStart, charset)

            val tags = LinkedHashMap<Int, List<Int>>()
            val controlStart = labelEnd
            if (numControlBytes > 0 && controlStart + numControlBytes <= end) {
                var valuePos = controlStart + numControlBytes
                var controlIdx = 0
                val pending = ArrayList<Triple<TagxDef, Int, Boolean>>()

                for (def in tagDefs) {
                    if (def.isEof) {
                        controlIdx++
                        continue
                    }
                    if (controlIdx >= numControlBytes) break
                    val controlByte = rec[controlStart + controlIdx].toInt() and 0xFF
                    val masked = controlByte and def.bitmask
                    if (masked == 0) continue

                    val trailingZeros = Integer.numberOfTrailingZeros(def.bitmask)
                    val valueCount = masked ushr trailingZeros
                    val maxMasked = def.bitmask ushr trailingZeros
                    val isVariableByteLen = (valueCount == maxMasked) && (Integer.bitCount(def.bitmask) > 1)
                    pending.add(Triple(def, valueCount, isVariableByteLen))
                }

                for ((def, countOrFlag, isVarLen) in pending) {
                    if (valuePos >= end) break
                    val values = ArrayList<Int>()
                    if (isVarLen) {
                        val (byteLen, lenBytes) = readForwardVwi(rec, valuePos, end)
                        valuePos += lenBytes
                        val blockEnd = minOf(valuePos + byteLen, end)
                        while (valuePos < blockEnd) {
                            val (v, consumed) = readForwardVwi(rec, valuePos, blockEnd)
                            if (consumed <= 0) break
                            valuePos += consumed
                            values.add(v)
                        }
                    } else {
                        val totalValues = countOrFlag * def.numValues
                        for (k in 0 until totalValues) {
                            if (valuePos >= end) break
                            val (v, consumed) = readForwardVwi(rec, valuePos, end)
                            if (consumed <= 0) break
                            valuePos += consumed
                            values.add(v)
                        }
                    }
                    if (values.isNotEmpty()) {
                        tags[def.tagId] = values
                    }
                }
            }

            out.add(IndxEntry(name = label, tags = tags))
        }
    }

    private fun parseCncxRecord(
        rec: ByteArray,
        recordOrdinal: Int,
        charset: Charset,
        out: MutableMap<Int, String>
    ) {
        val baseKey = recordOrdinal shl 16
        var pos = 0
        while (pos < rec.size) {
            val startPos = pos
            val (strLen, lenBytes) = readForwardVwi(rec, pos, rec.size)
            pos += lenBytes
            if (lenBytes <= 0 || strLen < 0 || pos + strLen > rec.size) break
            val value = String(rec, pos, strLen, charset)
            out[baseKey + startPos] = value
            pos += strLen
        }
    }
}
