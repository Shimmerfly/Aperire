package com.dollchestra.aperire.data.parser

import uniffi.aperire_core.extractHtmlBlocks
import uniffi.aperire_core.extractHtmlVisibleSnippet

internal object HtmlBlockExtractor {

    fun extractBlocksFromHtml(rawHtml: String, out: MutableList<String>) {
        if (rawHtml.isBlank()) return
        out.addAll(extractHtmlBlocks(rawHtml, isFragment = false))
    }

    fun extractBlocksFromFragment(rawHtml: String): List<String> {
        if (rawHtml.isBlank()) return emptyList()
        return extractHtmlBlocks(rawHtml, isFragment = true)
    }

    fun extractVisibleSnippet(
        rawHtml: String,
        maxLength: Int,
        isFragment: Boolean = false,
    ): String {
        if (rawHtml.isBlank() || maxLength <= 0) return ""
        return extractHtmlVisibleSnippet(rawHtml, maxLength.toUInt(), isFragment)
    }
}
