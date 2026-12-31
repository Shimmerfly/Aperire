package com.dollchestra.aperire.data.extension.builder

import com.dollchestra.aperire.data.parser.ChineseScriptConverter
import com.dollchestra.aperire.data.parser.toDomain
import com.dollchestra.aperire.data.parser.toFfi
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.extension.RemoteChapterContent
import com.dollchestra.aperire.domain.reader.BookSearchMatch
import com.dollchestra.aperire.domain.reader.BookSearchOptions
import com.dollchestra.aperire.domain.reader.BookSearchSnippetExtractor
import com.dollchestra.aperire.domain.reader.ChapterBundlePayload
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import uniffi.aperire_core.FfiKeyValue
import uniffi.aperire_core.FfiOnlineChapterInput
import uniffi.aperire_core.extensionBuildProxyRelativePath
import uniffi.aperire_core.extensionCountOnlineReadableChars
import uniffi.aperire_core.extensionExtractRemoteImageUrls
import uniffi.aperire_core.extensionFormatOnlineChapter
import uniffi.aperire_core.extensionFormatOnlineChapterWire
import uniffi.aperire_core.extensionRewriteHtmlImagesForEpub
import uniffi.aperire_core.extractHtmlBlocks
import uniffi.aperire_core.extractHtmlVisibleSnippet

data class FormattedOnlineChapter(
    val payload: ChapterBundlePayload,
    val imageUrlMap: Map<String, String>,
)

data class FormattedOnlineChapterWire(
    val wireBytes: ByteArray,
    val imageUrlMap: Map<String, String>,
)

/**
 * 将在线扩展拉取的 [RemoteChapterContent] 直接转换为阅读器终态 [ChapterBundlePayload]。
 *
 * 底层 HTML 净化、外链图片哈希改写与可读字数统计全部由 Rust `aperire-extension` 执行。
 */
object OnlineChapterBundleFormatter {

    const val PROXY_IMAGE_PREFIX = "ext-img/"

    fun format(
        content: RemoteChapterContent,
        chapterIndex: Int,
        resourcePrefix: String = "/",
        groupTitle: String? = content.groupTitle,
    ): FormattedOnlineChapter {
        val ffi = extensionFormatOnlineChapter(
            input = content.toFfiInput(groupTitle),
            chapterIndex = chapterIndex,
            resourcePrefix = resourcePrefix,
        )
        val imageMap = LinkedHashMap<String, String>(ffi.imageUrlMap.size)
        for (kv in ffi.imageUrlMap) {
            imageMap[kv.key] = kv.value
        }
        return FormattedOnlineChapter(
            payload = ffi.payload.toDomain(),
            imageUrlMap = imageMap,
        )
    }

    fun formatWire(
        content: RemoteChapterContent,
        chapterIndex: Int,
        resourcePrefix: String = "/",
        groupTitle: String? = content.groupTitle,
        conversionMode: ChineseConversionMode = ChineseConversionMode.None,
    ): FormattedOnlineChapterWire {
        val ffi = extensionFormatOnlineChapterWire(
            input = content.toFfiInput(groupTitle),
            chapterIndex = chapterIndex,
            resourcePrefix = resourcePrefix,
            conversionMode = conversionMode.toFfi(),
        )
        val imageMap = LinkedHashMap<String, String>(ffi.imageUrlMap.size)
        for (kv in ffi.imageUrlMap) {
            imageMap[kv.key] = kv.value
        }
        return FormattedOnlineChapterWire(
            wireBytes = ffi.wireBytes,
            imageUrlMap = imageMap,
        )
    }

    fun extractBlocks(
        content: RemoteChapterContent,
        groupTitle: String? = content.groupTitle,
    ): List<String> {
        val formatted = format(
            content = content,
            chapterIndex = 0,
            resourcePrefix = "/",
            groupTitle = groupTitle,
        )
        val html = formatted.payload.sectionHtml
        return if (html.isBlank()) emptyList() else extractHtmlBlocks(html, isFragment = true)
    }

    fun countReadableChars(content: RemoteChapterContent): Long =
        extensionCountOnlineReadableChars(content.toFfiInput(content.groupTitle))

    fun extractSnippet(content: RemoteChapterContent, maxLength: Int): String {
        if (content.bodyHtml.isBlank() || maxLength <= 0) return ""
        return extractHtmlVisibleSnippet(content.bodyHtml, maxLength.toUInt(), isFragment = true)
    }

    fun extractSearchBlocks(
        content: RemoteChapterContent,
        groupTitle: String? = content.groupTitle,
        conversionMode: ChineseConversionMode = ChineseConversionMode.None
    ): List<String> {
        val raw = extractBlocks(content, groupTitle)
        if (conversionMode == ChineseConversionMode.None || raw.isEmpty()) return raw
        return raw.map { ChineseScriptConverter.convertText(it, conversionMode) }
    }

    fun searchChapter(
        chapter: Chapter,
        content: RemoteChapterContent,
        query: String,
        maxMatches: Int = Int.MAX_VALUE,
        groupTitle: String? = content.groupTitle,
        options: BookSearchOptions = BookSearchOptions(),
        conversionMode: ChineseConversionMode = ChineseConversionMode.None
    ): List<BookSearchMatch> {
        if (query.isEmpty() || maxMatches <= 0) return emptyList()
        val effectiveQuery = ChineseScriptConverter.convertText(query, conversionMode)
        val blocks = extractSearchBlocks(content, groupTitle, conversionMode)
        if (blocks.isEmpty()) return emptyList()
        val displayTitle = ChineseScriptConverter.convertText(chapter.title, conversionMode)
        return BookSearchSnippetExtractor.findMatchesInBlocks(
            chapterIndex = chapter.index,
            chapterTitle = displayTitle,
            blocks = blocks,
            query = effectiveQuery,
            maxMatches = maxMatches,
            options = options,
        )
    }

    fun rewriteHtmlImagesForEpub(
        rawHtml: String,
        imageUrlToHref: (String) -> String?,
    ): String {
        val dummyInput = FfiOnlineChapterInput(
            title = "",
            groupTitle = null,
            authorNoteBefore = null,
            bodyHtml = rawHtml,
            authorNoteAfter = null,
            imageUrls = emptyList(),
        )
        val candidateUrls = extensionExtractRemoteImageUrls(dummyInput)
        val pairs = ArrayList<FfiKeyValue>(candidateUrls.size)
        for (url in candidateUrls) {
            val href = imageUrlToHref(url)
            if (href != null) {
                pairs.add(FfiKeyValue(key = url, value = href))
            }
        }
        return extensionRewriteHtmlImagesForEpub(rawHtml, pairs)
    }

    fun extractRemoteImageUrls(content: RemoteChapterContent): List<String> =
        extensionExtractRemoteImageUrls(content.toFfiInput(content.groupTitle))

    fun buildProxyRelativePath(remoteUrl: String): String =
        extensionBuildProxyRelativePath(remoteUrl)

    private fun RemoteChapterContent.toFfiInput(resolvedGroupTitle: String?): FfiOnlineChapterInput =
        FfiOnlineChapterInput(
            title = title,
            groupTitle = resolvedGroupTitle,
            authorNoteBefore = authorNoteBefore,
            bodyHtml = bodyHtml,
            authorNoteAfter = authorNoteAfter,
            imageUrls = imageUrls,
        )
}
