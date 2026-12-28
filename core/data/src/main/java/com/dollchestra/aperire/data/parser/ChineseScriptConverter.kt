package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.domain.reader.ChapterBundlePayload
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import com.dollchestra.aperire.domain.reader.ReaderJson
import uniffi.aperire_core.FfiChineseConversionMode
import uniffi.aperire_core.convertScriptHtml
import uniffi.aperire_core.convertScriptText

class CachedChapterBundle(
    val payload: ChapterBundlePayload
) {
    val json: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        ReaderJson.encodeToString(ChapterBundlePayload.serializer(), payload)
    }

    val utf8Bytes: ByteArray by lazy(LazyThreadSafetyMode.PUBLICATION) {
        json.toByteArray(Charsets.UTF_8)
    }

    val estimatedByteSize: Int = (payload.sectionHtml.length + payload.inlineCss.length) * 2 + 256

    fun toUtf8Bytes(mode: ChineseConversionMode): ByteArray {
        if (mode == ChineseConversionMode.None) return utf8Bytes
        val convertedPayload = ChineseScriptConverter.convertBundlePayload(payload, mode)
        if (convertedPayload === payload) return utf8Bytes
        return ReaderJson.encodeToString(ChapterBundlePayload.serializer(), convertedPayload)
            .toByteArray(Charsets.UTF_8)
    }
}

object ChineseScriptConverter {

    const val isSupported: Boolean = true

    fun convertText(text: String, mode: ChineseConversionMode): String {
        if (mode == ChineseConversionMode.None || text.isEmpty() || !containsCjkIdeograph(text)) {
            return text
        }
        return convertScriptText(text, mode.toFfi())
    }

    fun convertHtml(html: String, mode: ChineseConversionMode): String {
        if (mode == ChineseConversionMode.None || html.isEmpty()) return html
        return convertScriptHtml(html, mode.toFfi())
    }

    fun convertBundlePayload(
        payload: ChapterBundlePayload,
        mode: ChineseConversionMode
    ): ChapterBundlePayload {
        if (mode == ChineseConversionMode.None || payload.sectionHtml.isEmpty()) return payload
        val convertedHtml = convertHtml(payload.sectionHtml, mode)
        return if (convertedHtml == payload.sectionHtml) payload else payload.copy(sectionHtml = convertedHtml)
    }

    fun convertBundleJson(bundleJson: String, mode: ChineseConversionMode): String {
        if (mode == ChineseConversionMode.None || bundleJson.isEmpty()) return bundleJson
        val payload = runCatching {
            ReaderJson.decodeFromString<ChapterBundlePayload>(bundleJson)
        }.getOrNull() ?: return bundleJson
        val convertedPayload = convertBundlePayload(payload, mode)
        if (convertedPayload === payload) return bundleJson
        return ReaderJson.encodeToString(ChapterBundlePayload.serializer(), convertedPayload)
    }

    internal fun containsCjkIdeograph(text: String): Boolean {
        for (i in 0 until text.length) {
            val code = text[i].code
            if (code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF || code in 0xF900..0xFAFF) {
                return true
            }
        }
        return false
    }

    private fun ChineseConversionMode.toFfi(): FfiChineseConversionMode = when (this) {
        ChineseConversionMode.None -> FfiChineseConversionMode.NONE
        ChineseConversionMode.ToSimplified -> FfiChineseConversionMode.TO_SIMPLIFIED
        ChineseConversionMode.ToTraditional -> FfiChineseConversionMode.TO_TRADITIONAL
    }
}
