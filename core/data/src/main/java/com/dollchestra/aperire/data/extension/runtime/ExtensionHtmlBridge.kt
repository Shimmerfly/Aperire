package com.dollchestra.aperire.data.extension.runtime

import uniffi.aperire_core.extensionHtmlCleanChapter
import uniffi.aperire_core.extensionHtmlSelectAll
import uniffi.aperire_core.extensionHtmlSelectFirst

class ExtensionHtmlBridge {

    fun selectAll(html: String, cssSelector: String): String =
        extensionHtmlSelectAll(html, cssSelector)

    fun selectFirst(html: String, cssSelector: String): String =
        extensionHtmlSelectFirst(html, cssSelector)

    fun cleanChapterHtml(html: String): String =
        extensionHtmlCleanChapter(html)
}
