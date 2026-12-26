package com.dollchestra.aperire.domain.reader

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

enum class BookSearchScope {
    WholeBook,
    CurrentChapter
}

data class BookSearchOptions(
    val scope: BookSearchScope = BookSearchScope.WholeBook,
    val matchCase: Boolean = false,
    val wholeWord: Boolean = false
)

data class BookSearchMatch(
    val chapterIndex: Int,
    val chapterTitle: String,
    val blockIndex: Int,
    val chapterProgress: Float,
    val snippet: String,
    val matchStartInSnippet: Int,
    val matchEndInSnippet: Int,
    val occurrenceIndexInBlock: Int = 0,
    val occurrenceIndexInChapter: Int = 0
)

data class ChapterSearchGroup(
    val chapterIndex: Int,
    val chapterTitle: String,
    val matchCount: Int,
    val globalStartIndex: Int = 0,
    val matches: List<BookSearchMatch>? = null
) {
    val globalEndExclusive: Int
        get() = globalStartIndex + matchCount
}

data class BookSearchHighlight(
    val query: String = "",
    val activeMatch: BookSearchMatch? = null,
    val matchCase: Boolean = false,
    val wholeWord: Boolean = false,
    val locateRequestEpoch: Long = 0L
)

data class BookSearchState(
    val query: String = "",
    val effectiveQuery: String = "",
    val options: BookSearchOptions = BookSearchOptions(),
    val isSearching: Boolean = false,
    val totalMatchCount: Int = 0,
    val chapterGroups: List<ChapterSearchGroup> = emptyList(),
    val activeMatch: BookSearchMatch? = null,
    val activeGlobalIndex: Int = -1,
    val locateRequestEpoch: Long = 0L,
    val isInspecting: Boolean = false,
    val skippedUncachedChapters: Int = 0,
    val cachedChapterCount: Int = 0,
    val recentQueries: List<String> = emptyList()
) {
    val hasQuery: Boolean
        get() = query.trim().isNotEmpty()

    val hasResults: Boolean
        get() = totalMatchCount > 0 && chapterGroups.isNotEmpty()

    fun toHighlightSpec(): BookSearchHighlight {
        val highlightQuery = effectiveQuery.trim()
        if (highlightQuery.isEmpty()) return BookSearchHighlight()
        return BookSearchHighlight(
            query = highlightQuery,
            activeMatch = activeMatch,
            matchCase = options.matchCase,
            wholeWord = options.wholeWord,
            locateRequestEpoch = locateRequestEpoch
        )
    }
}

object BookSearchNavigator {
    const val EAGER_MATERIALIZE_THRESHOLD = 200

    fun buildScanOrder(
        chapterCount: Int,
        scope: BookSearchScope,
        priorityChapterIndex: Int
    ): IntArray {
        if (chapterCount <= 0) return IntArray(0)
        if (scope == BookSearchScope.CurrentChapter) {
            return if (priorityChapterIndex in 0 until chapterCount) {
                intArrayOf(priorityChapterIndex)
            } else {
                IntArray(0)
            }
        }
        if (priorityChapterIndex !in 0 until chapterCount) {
            return IntArray(chapterCount) { it }
        }
        val order = IntArray(chapterCount)
        var cursor = 0
        order[cursor++] = priorityChapterIndex
        var offset = 1
        while (cursor < chapterCount) {
            val next = priorityChapterIndex + offset
            if (next < chapterCount) order[cursor++] = next
            val prev = priorityChapterIndex - offset
            if (prev >= 0) order[cursor++] = prev
            offset++
        }
        return order
    }

    fun withPrefixSums(groups: List<ChapterSearchGroup>): Pair<List<ChapterSearchGroup>, Int> {
        if (groups.isEmpty()) return emptyList<ChapterSearchGroup>() to 0
        val sorted = if (isSortedByChapter(groups)) groups else groups.sortedBy { it.chapterIndex }
        var running = 0
        val indexed = ArrayList<ChapterSearchGroup>(sorted.size)
        for (group in sorted) {
            if (group.matchCount <= 0) continue
            indexed.add(
                if (group.globalStartIndex == running) group else group.copy(globalStartIndex = running)
            )
            running += group.matchCount
        }
        return indexed to running
    }

    fun findNearestGroupIndex(groups: List<ChapterSearchGroup>, targetChapterIndex: Int): Int {
        if (groups.isEmpty()) return -1
        var low = 0
        var high = groups.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val midChapter = groups[mid].chapterIndex
            when {
                midChapter < targetChapterIndex -> low = mid + 1
                midChapter > targetChapterIndex -> high = mid - 1
                else -> return mid
            }
        }
        if (low >= groups.size) return groups.lastIndex
        if (low == 0) return 0
        val prevDist = abs(targetChapterIndex - groups[low - 1].chapterIndex)
        val nextDist = abs(groups[low].chapterIndex - targetChapterIndex)
        return if (nextDist <= prevDist) low else low - 1
    }

    fun resolveGlobalIndex(groups: List<ChapterSearchGroup>, match: BookSearchMatch): Int {
        val groupIdx = binarySearchChapter(groups, match.chapterIndex)
        if (groupIdx < 0) return -1
        val group = groups[groupIdx]
        val localIndex = match.occurrenceIndexInChapter.coerceIn(0, (group.matchCount - 1).coerceAtLeast(0))
        return group.globalStartIndex + localIndex
    }

    fun resolveLocationForGlobalIndex(
        groups: List<ChapterSearchGroup>,
        globalIndex: Int
    ): Pair<ChapterSearchGroup, Int>? {
        if (groups.isEmpty() || globalIndex < 0) return null
        var low = 0
        var high = groups.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val group = groups[mid]
            when {
                globalIndex < group.globalStartIndex -> high = mid - 1
                globalIndex >= group.globalEndExclusive -> low = mid + 1
                else -> return group to (globalIndex - group.globalStartIndex)
            }
        }
        return null
    }

    fun wrapStepGlobalIndex(currentGlobalIndex: Int, delta: Int, totalMatchCount: Int): Int {
        if (totalMatchCount <= 0) return -1
        if (currentGlobalIndex !in 0 until totalMatchCount) {
            return if (delta >= 0) 0 else totalMatchCount - 1
        }
        return Math.floorMod(currentGlobalIndex + delta, totalMatchCount)
    }

    private fun isSortedByChapter(groups: List<ChapterSearchGroup>): Boolean {
        for (i in 1 until groups.size) {
            if (groups[i].chapterIndex < groups[i - 1].chapterIndex) return false
        }
        return true
    }

    private fun binarySearchChapter(groups: List<ChapterSearchGroup>, chapterIndex: Int): Int {
        var low = 0
        var high = groups.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val current = groups[mid].chapterIndex
            when {
                current < chapterIndex -> low = mid + 1
                current > chapterIndex -> high = mid - 1
                else -> return mid
            }
        }
        return -1
    }
}

/**
 * 与 WebView 端 `search-highlight.ts` 保持语义一致的全文匹配器。
 *
 * 统一执行 NFC 归一化、软连字符 (`\u00AD`) 与俄语重音符 (`\u0301`) 剥离、`ё/Ё -> е/Е` 折叠、
 * Unicode 空白（含 `\u00A0`）折叠，并保留折叠后坐标到原文偏移的精确映射，避免 `İ` 等大小写变长字符错位。
 */
object BookSearchMatcher {
    private const val SOFT_HYPHEN = '\u00AD'
    private const val COMBINING_ACUTE = '\u0301'

    data class MatchRange(
        val start: Int,
        val end: Int
    )

    internal class SearchTextProjection(
        val folded: String,
        private val origStart: IntArray?,
        private val origEnd: IntArray?
    ) {
        fun mapStart(foldedIndex: Int): Int = origStart?.get(foldedIndex) ?: foldedIndex

        fun mapEndExclusive(foldedEndExclusive: Int): Int =
            origEnd?.get(foldedEndExclusive - 1) ?: foldedEndExclusive
    }

    fun isSearchWhitespace(c: Char): Boolean = c.isWhitespace() || Character.isSpaceChar(c)

    fun isWordChar(c: Char): Boolean {
        if (c == '_') return true
        if (c.isDigit()) return true
        val type = Character.getType(c).toByte()
        if (type == Character.NON_SPACING_MARK ||
            type == Character.COMBINING_SPACING_MARK ||
            type == Character.ENCLOSING_MARK
        ) {
            return true
        }
        if (!c.isLetter()) return false
        return !isCjkOrIdeograph(c)
    }

    fun normalizeQuery(query: String, matchCase: Boolean): String =
        project(query, matchCase).folded

    fun hasWholeWordBoundaries(text: String, matchStart: Int, matchEnd: Int): Boolean {
        if (matchStart < 0 || matchEnd <= matchStart || matchEnd > text.length) return false
        val firstNeedsBoundary = isWordChar(text[matchStart])
        val lastNeedsBoundary = isWordChar(text[matchEnd - 1])
        if (firstNeedsBoundary && matchStart > 0 && isWordChar(text[matchStart - 1])) {
            return false
        }
        if (lastNeedsBoundary && matchEnd < text.length && isWordChar(text[matchEnd])) {
            return false
        }
        return true
    }

    fun findMatchRange(
        text: String,
        query: String,
        startIndex: Int,
        options: BookSearchOptions
    ): MatchRange? {
        val needle = normalizeQuery(query, options.matchCase)
        if (needle.isEmpty() || startIndex >= text.length) return null
        val projection = project(text, options.matchCase)
        val folded = projection.folded
        if (folded.length < needle.length) return null
        var cursor = 0
        while (cursor <= folded.length - needle.length) {
            val found = folded.indexOf(needle, startIndex = cursor)
            if (found < 0) return null
            val origStart = projection.mapStart(found)
            if (origStart >= startIndex &&
                (!options.wholeWord || hasWholeWordBoundaries(folded, found, found + needle.length))
            ) {
                return MatchRange(origStart, projection.mapEndExclusive(found + needle.length))
            }
            cursor = found + 1
        }
        return null
    }

    fun indexOfMatch(
        text: String,
        query: String,
        startIndex: Int,
        options: BookSearchOptions
    ): Int = findMatchRange(text, query, startIndex, options)?.start ?: -1

    fun countMatchesInText(
        text: String,
        query: String,
        options: BookSearchOptions = BookSearchOptions()
    ): Int {
        val needle = normalizeQuery(query, options.matchCase)
        if (needle.isEmpty()) return 0
        return countMatchesWithNormalizedQuery(text, needle, options)
    }

    fun countMatchesInBlocks(
        blocks: List<String>,
        query: String,
        options: BookSearchOptions = BookSearchOptions()
    ): Int {
        val needle = normalizeQuery(query, options.matchCase)
        if (needle.isEmpty() || blocks.isEmpty()) return 0
        var total = 0
        for (i in blocks.indices) {
            val block = blocks[i]
            if (block.isEmpty()) continue
            total += countMatchesWithNormalizedQuery(block, needle, options)
        }
        return total
    }

    internal fun countMatchesWithNormalizedQuery(
        text: String,
        normalizedQuery: String,
        options: BookSearchOptions
    ): Int {
        if (normalizedQuery.isEmpty() || text.isEmpty()) return 0
        val projection = project(text, options.matchCase)
        val folded = projection.folded
        if (folded.length < normalizedQuery.length) return 0
        var count = 0
        var searchFrom = 0
        while (searchFrom <= folded.length - normalizedQuery.length) {
            val found = folded.indexOf(normalizedQuery, startIndex = searchFrom)
            if (found < 0) break
            if (!options.wholeWord || hasWholeWordBoundaries(folded, found, found + normalizedQuery.length)) {
                count++
                searchFrom = found + normalizedQuery.length
            } else {
                searchFrom = found + 1
            }
        }
        return count
    }

    internal fun project(source: String, matchCase: Boolean): SearchTextProjection {
        if (source.isEmpty()) return SearchTextProjection("", null, null)
        if (canUseIdentityFastPath(source)) {
            val folded = if (matchCase) source else source.lowercase(Locale.ROOT)
            if (folded.length == source.length) {
                return SearchTextProjection(folded, null, null)
            }
        }
        return projectWithMapping(source, matchCase)
    }

    private fun canUseIdentityFastPath(source: String): Boolean {
        var prevSpace = false
        for (i in source.indices) {
            val c = source[i]
            if (isSpecialSearchChar(c)) return false
            if (isSearchWhitespace(c)) {
                val isCanonicalInnerSpace = c == ' ' && !prevSpace && i > 0 && i < source.lastIndex
                if (!isCanonicalInnerSpace) return false
                prevSpace = true
            } else {
                prevSpace = false
                if (c.code >= 0x0300 && isCombiningMark(c)) return false
            }
        }
        return true
    }

    private fun isSpecialSearchChar(c: Char): Boolean = when (c) {
        SOFT_HYPHEN, COMBINING_ACUTE, 'ё', 'Ё', '\u0130' -> true
        else -> false
    }

    private fun projectWithMapping(source: String, matchCase: Boolean): SearchTextProjection {
        val len = source.length
        val out = StringBuilder(len)
        var starts = IntArray(len.coerceAtLeast(8))
        var ends = IntArray(len.coerceAtLeast(8))
        var outLen = 0

        fun appendMapped(ch: Char, origStart: Int, origEnd: Int) {
            if (outLen >= starts.size) {
                val newCap = starts.size * 2
                starts = starts.copyOf(newCap)
                ends = ends.copyOf(newCap)
            }
            out.append(ch)
            starts[outLen] = origStart
            ends[outLen] = origEnd
            outLen++
        }

        var i = 0
        var hasContent = false
        var pendingWsStart = -1
        var pendingWsEnd = -1

        while (i < len) {
            val c = source[i]
            if (isSearchWhitespace(c)) {
                if (hasContent) {
                    if (pendingWsStart < 0) pendingWsStart = i
                    pendingWsEnd = i + 1
                }
                i++
            } else {
                val clusterStart = i
                val clusterEnd = advanceClusterEnd(source, i, len)
                i = clusterEnd
                val normalizedCluster = normalizeCluster(source, clusterStart, clusterEnd, matchCase)
                if (normalizedCluster.isNotEmpty()) {
                    if (pendingWsStart >= 0) {
                        appendMapped(' ', pendingWsStart, pendingWsEnd)
                        pendingWsStart = -1
                    }
                    hasContent = true
                    for (k in normalizedCluster.indices) {
                        appendMapped(normalizedCluster[k], clusterStart, clusterEnd)
                    }
                }
            }
        }

        return SearchTextProjection(
            folded = out.toString(),
            origStart = starts,
            origEnd = ends
        )
    }

    private fun advanceClusterEnd(source: String, start: Int, len: Int): Int {
        var end = start + Character.charCount(Character.codePointAt(source, start))
        while (end < len) {
            val cp = Character.codePointAt(source, end)
            if (!isCombiningCodePoint(cp)) return end
            end += Character.charCount(cp)
        }
        return end
    }

    private fun normalizeCluster(
        source: String,
        start: Int,
        end: Int,
        matchCase: Boolean
    ): String {
        if (end - start == 1) {
            val c = source[start]
            if (c == SOFT_HYPHEN || c == COMBINING_ACUTE) return ""
            val foldedYo = when (c) {
                'ё' -> 'е'
                'Ё' -> 'Е'
                else -> c
            }
            if (matchCase) return foldedYo.toString()
            if (foldedYo == '\u0130') return foldedYo.toString().lowercase(Locale.ROOT)
            return foldedYo.lowercaseChar().toString()
        }

        val raw = source.substring(start, end)
        val nfc = Normalizer.normalize(raw, Normalizer.Form.NFC)
        val cleaned = buildString(nfc.length) {
            for (k in nfc.indices) {
                val ch = nfc[k]
                if (ch == SOFT_HYPHEN || ch == COMBINING_ACUTE) continue
                append(
                    when (ch) {
                        'ё' -> 'е'
                        'Ё' -> 'Е'
                        else -> ch
                    }
                )
            }
        }
        return if (matchCase || cleaned.isEmpty()) cleaned else cleaned.lowercase(Locale.ROOT)
    }

    private fun isCombiningMark(c: Char): Boolean {
        val type = Character.getType(c).toByte()
        return type == Character.NON_SPACING_MARK ||
            type == Character.COMBINING_SPACING_MARK ||
            type == Character.ENCLOSING_MARK
    }

    private fun isCombiningCodePoint(cp: Int): Boolean {
        val type = Character.getType(cp).toByte()
        return type == Character.NON_SPACING_MARK ||
            type == Character.COMBINING_SPACING_MARK ||
            type == Character.ENCLOSING_MARK
    }

    private fun isCjkOrIdeograph(c: Char): Boolean {
        val code = c.code
        return code in 0x3040..0x30FF || // Hiragana & Katakana
            code in 0x3400..0x4DBF || // CJK Unified Ideographs Extension A
            code in 0x4E00..0x9FFF || // CJK Unified Ideographs
            code in 0xAC00..0xD7AF || // Hangul Syllables
            code in 0xF900..0xFAFF || // CJK Compatibility Ideographs
            code in 0xFF66..0xFF9F // Halfwidth Katakana
    }
}

/**
 * 书内全文搜索的纯文本片段裁剪与关键词定位辅助工具。
 */
object BookSearchSnippetExtractor {
    private const val LEADING_CONTEXT_CHARS = 14
    private const val TRAILING_CONTEXT_CHARS = 48
    private const val MAX_START_SNAP_ADVANCE = 6
    private const val ELLIPSIS = "\u2026"

    data class SnippetWindow(
        val text: String,
        val matchStart: Int,
        val matchEnd: Int
    )

    fun extractWindow(
        source: String,
        matchStart: Int,
        matchLength: Int,
        leadingChars: Int = LEADING_CONTEXT_CHARS,
        trailingChars: Int = TRAILING_CONTEXT_CHARS
    ): SnippetWindow {
        if (source.isEmpty() || matchLength <= 0) {
            return SnippetWindow(text = "", matchStart = 0, matchEnd = 0)
        }
        val safeStart = matchStart.coerceIn(0, source.length)
        val safeEnd = (safeStart + matchLength).coerceIn(safeStart, source.length)

        val rawWindowStart = (safeStart - leadingChars).coerceAtLeast(0)
        val windowStart = resolveSmartWindowStart(source, rawWindowStart, safeStart)
        val windowEnd = (safeEnd + trailingChars).coerceAtMost(source.length)

        val rawSlice = source.substring(windowStart, windowEnd)
        val normalized = StringBuilder(rawSlice.length + 2)
        val hasLeadingEllipsis = windowStart > 0
        val hasTrailingEllipsis = windowEnd < source.length
        if (hasLeadingEllipsis) normalized.append(ELLIPSIS)

        val localMatchStart = safeStart - windowStart
        val localMatchEnd = safeEnd - windowStart
        var mappedStart = -1
        var mappedEnd = -1
        var prevSpace = false

        for (i in rawSlice.indices) {
            if (i == localMatchStart && mappedStart == -1) {
                mappedStart = normalized.length
            }
            val c = rawSlice[i]
            if (BookSearchMatcher.isSearchWhitespace(c)) {
                if (!prevSpace && normalized.isNotEmpty() && !(hasLeadingEllipsis && normalized.length == ELLIPSIS.length)) {
                    normalized.append(' ')
                    prevSpace = true
                }
            } else {
                normalized.append(c)
                prevSpace = false
            }
            if (i + 1 == localMatchEnd && mappedEnd == -1) {
                mappedEnd = normalized.length
            }
        }

        if (mappedStart == -1) mappedStart = normalized.length
        if (mappedEnd == -1) mappedEnd = normalized.length

        while (normalized.length > mappedEnd && normalized.last() == ' ') {
            normalized.setLength(normalized.length - 1)
        }
        if (hasTrailingEllipsis) normalized.append(ELLIPSIS)

        return SnippetWindow(
            text = normalized.toString(),
            matchStart = mappedStart.coerceIn(0, normalized.length),
            matchEnd = mappedEnd.coerceIn(mappedStart.coerceIn(0, normalized.length), normalized.length)
        )
    }

    private fun resolveSmartWindowStart(source: String, rawStart: Int, matchStart: Int): Int {
        if (rawStart <= 0 || rawStart >= matchStart) return rawStart
        val maxSnap = minOf(rawStart + MAX_START_SNAP_ADVANCE, matchStart - 1)
        if (maxSnap < rawStart) return rawStart
        for (i in rawStart..maxSnap) {
            val c = source[i]
            if (isClauseBoundary(c)) {
                var next = i + 1
                while (next < matchStart && BookSearchMatcher.isSearchWhitespace(source[next])) next++
                if (next < matchStart) return next
            }
        }
        if (BookSearchMatcher.isWordChar(source[rawStart]) && BookSearchMatcher.isWordChar(source[rawStart - 1])) {
            for (i in rawStart..maxSnap) {
                if (BookSearchMatcher.isSearchWhitespace(source[i])) {
                    var next = i + 1
                    while (next < matchStart && BookSearchMatcher.isSearchWhitespace(source[next])) next++
                    if (next < matchStart) return next
                }
            }
        }
        return rawStart
    }

    private fun isClauseBoundary(c: Char): Boolean = when (c) {
        '。', '！', '？', '；', '，', '、', '：', '!', '?', ';', ',', ':', '\n', '\r' -> true
        else -> false
    }

    fun findMatchesInBlocks(
        chapterIndex: Int,
        chapterTitle: String,
        blocks: List<String>,
        query: String,
        maxMatches: Int = Int.MAX_VALUE,
        options: BookSearchOptions = BookSearchOptions()
    ): List<BookSearchMatch> {
        val needle = BookSearchMatcher.normalizeQuery(query, options.matchCase)
        if (needle.isEmpty() || maxMatches <= 0 || blocks.isEmpty()) return emptyList()
        val matches = ArrayList<BookSearchMatch>()
        val totalBlocks = blocks.size.coerceAtLeast(1)
        var occurrenceInChapter = 0
        for (blockIndex in blocks.indices) {
            if (matches.size >= maxMatches) break
            val blockText = blocks[blockIndex]
            if (blockText.isEmpty()) continue
            val projection = BookSearchMatcher.project(blockText, options.matchCase)
            val folded = projection.folded
            if (folded.length < needle.length) continue
            var searchFrom = 0
            var occurrenceInBlock = 0
            while (matches.size < maxMatches && searchFrom <= folded.length - needle.length) {
                val found = folded.indexOf(needle, startIndex = searchFrom)
                if (found < 0) {
                    searchFrom = folded.length
                } else if (
                    options.wholeWord &&
                    !BookSearchMatcher.hasWholeWordBoundaries(folded, found, found + needle.length)
                ) {
                    searchFrom = found + 1
                } else {
                    val origStart = projection.mapStart(found)
                    val origEnd = projection.mapEndExclusive(found + needle.length)
                    val window = extractWindow(blockText, origStart, origEnd - origStart)
                    matches.add(
                        BookSearchMatch(
                            chapterIndex = chapterIndex,
                            chapterTitle = chapterTitle,
                            blockIndex = blockIndex,
                            chapterProgress = (blockIndex.toFloat() / totalBlocks.toFloat()).coerceIn(0f, 1f),
                            snippet = window.text,
                            matchStartInSnippet = window.matchStart,
                            matchEndInSnippet = window.matchEnd,
                            occurrenceIndexInBlock = occurrenceInBlock++,
                            occurrenceIndexInChapter = occurrenceInChapter++
                        )
                    )
                    searchFrom = found + needle.length
                }
            }
        }
        return matches
    }
}
