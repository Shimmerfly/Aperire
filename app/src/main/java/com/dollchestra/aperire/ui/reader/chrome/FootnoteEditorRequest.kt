package com.dollchestra.aperire.ui.reader.chrome

sealed interface FootnoteEditorRequest {
    data class NewCustom(
        val chapterIndex: Int,
        val quote: String,
        val startCharOffset: Int?,
        val endCharOffset: Int?,
        val textPrefix: String,
        val textSuffix: String,
        val isCrossBlock: Boolean,
    ) : FootnoteEditorRequest

    data class EditCustom(
        val bookmarkUuid: String,
        val chapterIndex: Int,
        val quote: String,
        val initialContent: String,
        val startCharOffset: Int?,
        val endCharOffset: Int?,
        val textPrefix: String,
        val textSuffix: String,
        val isCrossBlock: Boolean,
        val isPinned: Boolean = false,
    ) : FootnoteEditorRequest

    data class EditNative(
        val chapterIndex: Int,
        val nativeKey: String,
        val nativeAnchorId: String?,
        val quote: String,
        val initialContent: String,
        val existingUuid: String = "",
    ) : FootnoteEditorRequest
}
