package com.dollchestra.aperire.domain.book

import kotlinx.serialization.Serializable

/**
 * 统一阅读书签实体：涵盖纯书签、页/章笔记与划词弹注三种形态。
 *
 * - 纯书签：`quote.isBlank() && content.isBlank()`
 * - 笔记：`quote.isBlank() && content.isNotBlank()`
 * - 划词弹注：`quote.isNotBlank()`（通过 `charOffset..endCharOffset` 与上下文在正文内联渲染）
 */
data class Bookmark(
    val id: Long = 0,
    val bookmarkUuid: String = "",
    val bookId: Long,
    val chapterIndex: Int,
    val charOffset: Int,
    val endCharOffset: Int? = null,
    val chapterTitle: String? = null,
    val title: String = "",
    val snippet: String = "",
    val quote: String = "",
    val textPrefix: String = "",
    val textSuffix: String = "",
    val isCrossBlock: Boolean = false,
    val content: String = "",
    val pinnedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
) {
    val isInlineFootnote: Boolean get() = quote.isNotBlank()
    val hasNote: Boolean get() = content.isNotBlank()
    val isPlainBookmark: Boolean get() = !isInlineFootnote && !hasNote
    val isPinned: Boolean get() = pinnedAt != null
    val isDeleted: Boolean get() = deletedAt != null
}

fun Bookmark.matchesPlainBookmarkOffset(targetChapterIndex: Int, targetCharOffset: Int): Boolean {
    return isPlainBookmark && chapterIndex == targetChapterIndex && charOffset == targetCharOffset
}

@Serializable
enum class NativeFootnotePatchOp {
    OVERRIDE,
    DELETE,
}

/**
 * 原书 EPUB 自带弹注的 DOM 覆写/隐藏补丁，独立于用户书签列表。
 */
data class NativeFootnotePatch(
    val id: Long = 0,
    val patchUuid: String = "",
    val bookId: Long,
    val chapterIndex: Int,
    val nativeKey: String,
    val nativeAnchorId: String? = null,
    val op: NativeFootnotePatchOp,
    val content: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
) {
    val isDeleted: Boolean get() = deletedAt != null
}
