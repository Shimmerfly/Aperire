package com.dollchestra.aperire.domain.book

import kotlinx.serialization.Serializable

private val CJK_COVER_MARKERS = arrayOf("封面", "表紙", "表纸")
private const val ASCII_COVER_MARKER = "cover"
private const val DEFAULT_COVER_TITLE = "封面"
private const val SYNTHETIC_COVER_NODE_ID = "toc_cover_0"

private fun parseResourcePaths(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    val pipeIndex = raw.indexOf('|')
    if (pipeIndex == -1) {
        val trimmed = raw.trim()
        return if (trimmed.isEmpty()) emptyList() else listOf(trimmed)
    }
    val result = ArrayList<String>(4)
    var start = 0
    val len = raw.length
    while (start < len) {
        val nextPipe = raw.indexOf('|', start).let { if (it == -1) len else it }
        val segment = raw.substring(start, nextPipe).trim()
        if (segment.isNotEmpty()) {
            result.add(segment)
        }
        start = nextPipe + 1
    }
    return result
}

private fun Char.isAsciiLetter(): Boolean =
    this in 'a'..'z' || this in 'A'..'Z'

private fun hasCoverMarker(text: String): Boolean {
    if (text.isEmpty()) return false
    for (marker in CJK_COVER_MARKERS) {
        if (text.contains(marker)) return true
    }
    var startIndex = 0
    val markerLen = ASCII_COVER_MARKER.length
    while (startIndex <= text.length - markerLen) {
        val matchIdx = text.indexOf(ASCII_COVER_MARKER, startIndex, ignoreCase = true)
        if (matchIdx == -1) break
        val leftBounded = matchIdx == 0 || !text[matchIdx - 1].isAsciiLetter()
        val endIdx = matchIdx + markerLen
        val rightBounded = endIdx == text.length || !text[endIdx].isAsciiLetter()
        if (leftBounded && rightBounded) return true
        startIndex = matchIdx + 1
    }
    return false
}

/**
 * 章节领域实体。
 *
 * [resourcePath] 在多卷合并时以 `|` 分隔；[isCover] 仅当索引为第 0 章且命中独立封面语义时成立。
 */
data class Chapter(
    val bookId: Long,
    val index: Int,
    val title: String,
    val startByteOffset: Long = 0L,
    val byteLength: Long = 0L,
    val resourcePath: String? = null,
    val charCount: Long = 0L,
    val anchorId: String? = null,
    val remoteChapterId: String? = null
) {
    val resourcePaths: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        parseResourcePaths(resourcePath)
    }

    val primaryResourcePath: String
        get() = resourcePath?.let {
            val pipe = it.indexOf('|')
            if (pipe == -1) it.trim().ifEmpty { null } else it.substring(0, pipe).trim().ifEmpty { null }
        } ?: "chapter_${index}.html"

    val isCover: Boolean by lazy(LazyThreadSafetyMode.PUBLICATION) {
        index == 0 && (hasCoverMarker(title) || resourcePaths.any { hasCoverMarker(it.substringBefore('#')) })
    }
}

/**
 * 树形分层大纲目录节点模型 (Table of Contents Node)。
 */
@Serializable
data class TocNode(
    val id: String,
    val title: String,
    val level: Int = 0,
    val targetChapterIndex: Int? = null,
    val targetAnchor: String? = null,
    val children: List<TocNode> = emptyList()
) {
    val hasChildren: Boolean
        get() = children.isNotEmpty()

    val isCategoryHeader: Boolean
        get() = targetChapterIndex == null && hasChildren

    val firstNavigableChapterIndex: Int?
        get() = targetChapterIndex ?: children.firstNotNullOfOrNull { it.firstNavigableChapterIndex }

    /**
     * 递归查找指定章节索引在当前子树下的有序祖先容器节点 ID 链条。
     */
    fun findAncestors(targetIndex: Int): List<String>? {
        val path = ArrayList<String>(4)
        return if (collectAncestors(targetIndex, path)) path else null
    }

    private fun collectAncestors(targetIndex: Int, path: ArrayList<String>): Boolean {
        if (children.isNotEmpty()) {
            path.add(id)
            for (child in children) {
                if (child.collectAncestors(targetIndex, path)) {
                    return true
                }
            }
            path.removeAt(path.size - 1)
        }
        return targetChapterIndex == targetIndex
    }
}

/**
 * 从顶级 [TocNode] 列表中查找包含目标章节索引的所有祖先节点 ID 集合。
 */
fun List<TocNode>.findAncestorsForChapter(chapterIndex: Int): Set<String> {
    for (node in this) {
        val ancestors = node.findAncestors(chapterIndex)
        if (ancestors != null) {
            return if (ancestors.isEmpty()) emptySet() else ancestors.toSet()
        }
    }
    return emptySet()
}

/**
 * 按目录树深度优先顺序收集指定物理章节内全部不重复子章节锚点 ID。
 */
fun List<TocNode>.collectChapterAnchors(chapterIndex: Int): List<String> {
    val result = ArrayList<String>()
    val seen = HashSet<String>()
    fun walk(nodes: List<TocNode>) {
        for (node in nodes) {
            if (node.targetChapterIndex == chapterIndex) {
                val anchor = node.targetAnchor?.trim()
                if (!anchor.isNullOrEmpty() && seen.add(anchor.lowercase())) {
                    result.add(anchor)
                }
            }
            if (node.children.isNotEmpty()) {
                walk(node.children)
            }
        }
    }
    walk(this)
    return result
}

/**
 * 解析当前阅读位置对应的唯一命中目录节点（优先精确匹配子章节锚点，否则回落到章节根节点或首个同章节点）。
 */
fun List<TocNode>.resolveActiveTocNode(
    chapterIndex: Int,
    activeAnchorId: String?
): TocNode? {
    val normalizedAnchor = activeAnchorId?.trim()?.takeIf { it.isNotEmpty() }
    var rootCandidate: TocNode? = null
    var firstCandidate: TocNode? = null

    fun walk(nodes: List<TocNode>): TocNode? {
        for (node in nodes) {
            if (node.targetChapterIndex == chapterIndex) {
                if (firstCandidate == null) firstCandidate = node
                val nodeAnchor = node.targetAnchor?.trim()?.takeIf { it.isNotEmpty() }
                if (normalizedAnchor != null && nodeAnchor.equals(normalizedAnchor, ignoreCase = true)) {
                    return node
                }
                if (rootCandidate == null && nodeAnchor == null) {
                    rootCandidate = node
                }
            }
            if (node.children.isNotEmpty()) {
                walk(node.children)?.let { return it }
            }
        }
        return null
    }

    return walk(this) ?: rootCandidate ?: firstCandidate
}

/**
 * 整合图书原始大纲目录树与底层物理章节列表，在物理首章为封面且未收录于大纲时自动前置合成封面节点。
 */
fun buildFullTocTree(
    bookTocTree: List<TocNode>,
    chapters: List<Chapter>,
    defaultCoverTitle: String = DEFAULT_COVER_TITLE
): List<TocNode> {
    val rawTocTree = bookTocTree.ifEmpty {
        chapters.map { ch ->
            TocNode(
                id = "ch_${ch.index}",
                title = ch.title,
                level = 0,
                targetChapterIndex = ch.index
            )
        }
    }

    val firstChapter = chapters.firstOrNull()
    val hasCoverChapter = firstChapter?.isCover == true
    val hasCoverInToc = hasCoverChapter && rawTocTree.any { it.findAncestors(0) != null }

    return if (hasCoverChapter && !hasCoverInToc) {
        listOf(
            TocNode(
                id = SYNTHETIC_COVER_NODE_ID,
                title = firstChapter.title.ifBlank { defaultCoverTitle },
                level = 0,
                targetChapterIndex = 0
            )
        ) + rawTocTree
    } else {
        rawTocTree
    }
}


