package com.dollchestra.aperire.data.parser

import android.icu.text.Transliterator
import android.os.Build
import com.dollchestra.aperire.domain.reader.ChapterBundlePayload
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import com.dollchestra.aperire.domain.reader.ReaderJson

/**
 * 不可变章节渲染载荷缓存单元：默认模式零拷贝复用预编码 UTF-8 字节，简繁转换模式直接转换 [payload] 免反序列化。
 */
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

/**
 * 基于 Android 原生 ICU [Transliterator] 的中文简繁转换器。
 * 仅作用于 HTML 文本节点，跳过标签、属性、实体及 `<script>`/`<style>` 块，
 * 严格保持 1:1 字符长度不变以维系书签、搜索与 TTS 偏移锚点。
 */
object ChineseScriptConverter {

    val isSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    private val toSimplifiedLocal = ThreadLocal.withInitial {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { Transliterator.getInstance("Traditional-Simplified") }.getOrNull()
        } else {
            null
        }
    }

    private val toTraditionalLocal = ThreadLocal.withInitial {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { Transliterator.getInstance("Simplified-Traditional") }.getOrNull()
        } else {
            null
        }
    }

    fun convertText(text: String, mode: ChineseConversionMode): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return text
        if (mode == ChineseConversionMode.None || text.isEmpty() || !containsCjkIdeograph(text)) {
            return text
        }
        val transliterator = when (mode) {
            ChineseConversionMode.None -> return text
            ChineseConversionMode.ToSimplified -> toSimplifiedLocal.get()
            ChineseConversionMode.ToTraditional -> toTraditionalLocal.get()
        } ?: return text
        return transliterator.transliterate(text)
    }

    fun convertHtml(html: String, mode: ChineseConversionMode): String {
        if (mode == ChineseConversionMode.None || html.isEmpty()) return html
        return convertHtmlTextNodes(html) { segment -> convertText(segment, mode) }
    }

    fun convertBundlePayload(
        payload: ChapterBundlePayload,
        mode: ChineseConversionMode
    ): ChapterBundlePayload {
        if (mode == ChineseConversionMode.None || payload.sectionHtml.isEmpty()) return payload
        val convertedHtml = convertHtml(payload.sectionHtml, mode)
        return if (convertedHtml === payload.sectionHtml) payload else payload.copy(sectionHtml = convertedHtml)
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

    internal fun convertHtmlTextNodes(
        html: String,
        transform: (String) -> String
    ): String {
        if (html.isEmpty()) return html
        val len = html.length
        val out = StringBuilder(len)
        var i = 0
        var textStart = 0
        var rawTextEndTag: String? = null

        fun flushText(endIndex: Int) {
            if (endIndex <= textStart) return
            val segment = html.substring(textStart, endIndex)
            if (containsCjkIdeograph(segment)) {
                out.append(transform(segment))
            } else {
                out.append(segment)
            }
        }

        while (i < len) {
            if (rawTextEndTag != null) {
                val closeIdx = html.indexOf(rawTextEndTag, startIndex = i, ignoreCase = true)
                if (closeIdx < 0) {
                    out.append(html, i, len)
                    return out.toString()
                }
                val tagCloseEnd = html.indexOf('>', startIndex = closeIdx + rawTextEndTag.length)
                val nextIdx = if (tagCloseEnd >= 0) tagCloseEnd + 1 else len
                out.append(html, i, nextIdx)
                i = nextIdx
                textStart = nextIdx
                rawTextEndTag = null
                continue
            }

            val ch = html[i]
            if (ch == '<') {
                flushText(i)
                when {
                    html.startsWith("<!--", i) -> {
                        val commentEnd = html.indexOf("-->", i + 4)
                        val nextIdx = if (commentEnd >= 0) commentEnd + 3 else len
                        out.append(html, i, nextIdx)
                        i = nextIdx
                        textStart = nextIdx
                    }
                    html.startsWith("<![CDATA[", i) -> {
                        val cdataEnd = html.indexOf("]]>", i + 9)
                        val nextIdx = if (cdataEnd >= 0) cdataEnd + 3 else len
                        out.append(html, i, nextIdx)
                        i = nextIdx
                        textStart = nextIdx
                    }
                    else -> {
                        val tagEnd = findTagEnd(html, i)
                        val nextIdx = if (tagEnd >= 0) tagEnd + 1 else len
                        out.append(html, i, nextIdx)
                        rawTextEndTag = detectRawTextEndTag(html, i, nextIdx)
                        i = nextIdx
                        textStart = nextIdx
                    }
                }
                continue
            }

            if (ch == '&') {
                val entityEnd = findHtmlEntityEnd(html, i)
                if (entityEnd > i) {
                    flushText(i)
                    out.append(html, i, entityEnd + 1)
                    i = entityEnd + 1
                    textStart = i
                    continue
                }
            }

            i += 1
        }

        flushText(len)
        return out.toString()
    }

    private fun findTagEnd(html: String, start: Int): Int {
        var i = start + 1
        var quote = '\u0000'
        val len = html.length
        while (i < len) {
            val c = html[i]
            if (quote != '\u0000') {
                if (c == quote) quote = '\u0000'
            } else {
                when (c) {
                    '"', '\'' -> quote = c
                    '>' -> return i
                }
            }
            i += 1
        }
        return -1
    }

    private fun detectRawTextEndTag(html: String, tagStart: Int, tagEndExclusive: Int): String? {
        if (tagEndExclusive - tagStart < 7) return null
        if (html[tagStart + 1] == '/') return null
        // 自闭合标签（如 <script ... />）不进入原始文本模式
        var lastBeforeClose = tagEndExclusive - 2
        while (lastBeforeClose > tagStart && html[lastBeforeClose].isWhitespace()) {
            lastBeforeClose -= 1
        }
        if (lastBeforeClose > tagStart && html[lastBeforeClose] == '/') return null

        var nameEnd = tagStart + 1
        while (nameEnd < tagEndExclusive - 1 && html[nameEnd].isLetter()) {
            nameEnd += 1
        }
        val tagName = html.substring(tagStart + 1, nameEnd)
        return when {
            tagName.equals("script", ignoreCase = true) -> "</script"
            tagName.equals("style", ignoreCase = true) -> "</style"
            else -> null
        }
    }

    private fun findHtmlEntityEnd(html: String, ampIndex: Int): Int {
        val maxEnd = minOf(html.length - 1, ampIndex + 12)
        var i = ampIndex + 1
        if (i <= maxEnd && html[i] == '#') {
            i += 1
            if (i <= maxEnd && (html[i] == 'x' || html[i] == 'X')) {
                i += 1
            }
        }
        val bodyStart = i
        while (i <= maxEnd) {
            val c = html[i]
            if (c == ';') {
                return if (i > bodyStart) i else -1
            }
            if (!c.isLetterOrDigit()) return -1
            i += 1
        }
        return -1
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
}
