package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookSearchSnippetExtractorTest {

    @Test
    fun extractWindowNormalizesWhitespaceAndKeepsHighlightBoundsAligned() {
        val source = "Prefix text before   the\n\tMagic   Lantern appears inside a very long paragraph for testing context trimming."
        val start = source.indexOf("Magic")
        val window = BookSearchSnippetExtractor.extractWindow(source, start, "Magic".length, leadingChars = 10, trailingChars = 12)

        assertTrue(window.text.startsWith("\u2026"))
        assertTrue(window.text.endsWith("\u2026"))
        assertEquals("Magic", window.text.substring(window.matchStart, window.matchEnd))
    }

    @Test
    fun extractWindowSnapsLeadingBoundaryToClauseAndKeepsKeywordCloseToStart() {
        val source = "前面有一大段铺垫文字用来说明背景，然而，既然是来自学生的提问，作为老师就不能置之不理。于是我开始认真思索。"
        val start = source.indexOf("老师")
        val window = BookSearchSnippetExtractor.extractWindow(source, start, "老师".length)

        assertEquals("老师", window.text.substring(window.matchStart, window.matchEnd))
        assertTrue("Keyword should start early enough to stay within 2 lines", window.matchStart <= 16)
        assertTrue("Should snap cleanly after clause punctuation", window.text.startsWith("\u2026既然是来自学生的提问"))
    }

    @Test
    fun findMatchesInBlocksComputesBlockIndexAndRespectsLimit() {
        val blocks = listOf(
            "第一章 初遇",
            "星光洒在古老的石桥上，星光微弱却温暖。",
            "无关的过渡段落。",
            "远处的星光再次闪烁。"
        )

        val allMatches = BookSearchSnippetExtractor.findMatchesInBlocks(
            chapterIndex = 3,
            chapterTitle = "第一章 初遇",
            blocks = blocks,
            query = "星光",
            maxMatches = 10
        )

        assertEquals(3, allMatches.size)
        assertEquals(1, allMatches[0].blockIndex)
        assertEquals(0, allMatches[0].occurrenceIndexInBlock)
        assertEquals(0, allMatches[0].occurrenceIndexInChapter)
        assertEquals(1, allMatches[1].blockIndex)
        assertEquals(1, allMatches[1].occurrenceIndexInBlock)
        assertEquals(1, allMatches[1].occurrenceIndexInChapter)
        assertEquals(3, allMatches[2].blockIndex)
        assertEquals(0, allMatches[2].occurrenceIndexInBlock)
        assertEquals(2, allMatches[2].occurrenceIndexInChapter)
        allMatches.forEach { match ->
            assertEquals("星光", match.snippet.substring(match.matchStartInSnippet, match.matchEndInSnippet))
        }

        val limited = BookSearchSnippetExtractor.findMatchesInBlocks(
            chapterIndex = 3,
            chapterTitle = "第一章 初遇",
            blocks = blocks,
            query = "星光",
            maxMatches = 2
        )
        assertEquals(2, limited.size)
    }

    @Test
    fun matcherRespectsCaseSensitivityAndWholeWordForLatinAndCjk() {
        val blocks = listOf(
            "Cat category cat's 这只cat很可爱 这只category不行",
            "远处的星光再次闪烁。"
        )

        val caseSensitive = BookSearchMatcher.countMatchesInBlocks(
            blocks = blocks,
            query = "Cat",
            options = BookSearchOptions(matchCase = true, wholeWord = false)
        )
        assertEquals(1, caseSensitive)

        val wholeWordEnglish = BookSearchMatcher.countMatchesInBlocks(
            blocks = blocks,
            query = "cat",
            options = BookSearchOptions(matchCase = false, wholeWord = true)
        )
        assertEquals(3, wholeWordEnglish)

        val wholeWordCjk = BookSearchMatcher.countMatchesInBlocks(
            blocks = blocks,
            query = "星光",
            options = BookSearchOptions(matchCase = false, wholeWord = true)
        )
        assertEquals(1, wholeWordCjk)
    }

    @Test
    fun navigatorComputesPrefixSumsGlobalResolutionAndDefaultExpansion() {
        val rawGroups = listOf(
            ChapterSearchGroup(chapterIndex = 10, chapterTitle = "Ch10", matchCount = 120),
            ChapterSearchGroup(chapterIndex = 2, chapterTitle = "Ch2", matchCount = 50),
            ChapterSearchGroup(chapterIndex = 6, chapterTitle = "Ch6", matchCount = 80),
            ChapterSearchGroup(chapterIndex = 20, chapterTitle = "Ch20", matchCount = 40)
        )

        val (groups, total) = BookSearchNavigator.withPrefixSums(rawGroups)
        assertEquals(290, total)
        assertEquals(listOf(2, 6, 10, 20), groups.map { it.chapterIndex })
        assertEquals(listOf(0, 50, 130, 250), groups.map { it.globalStartIndex })

        val resolved = BookSearchNavigator.resolveLocationForGlobalIndex(groups, 135)
        assertNotNull(resolved)
        assertEquals(10, resolved!!.first.chapterIndex)
        assertEquals(5, resolved.second)

        assertEquals(289, BookSearchNavigator.wrapStepGlobalIndex(0, -1, total))
        assertEquals(0, BookSearchNavigator.wrapStepGlobalIndex(289, 1, total))
        assertEquals(2, BookSearchNavigator.findNearestGroupIndex(groups, targetChapterIndex = 9))
    }

    @Test
    fun navigatorBuildScanOrderExpandsOutwardFromPriorityChapter() {
        val outward = BookSearchNavigator.buildScanOrder(
            chapterCount = 6,
            scope = BookSearchScope.WholeBook,
            priorityChapterIndex = 2
        )
        assertEquals(listOf(2, 3, 1, 4, 0, 5), outward.toList())

        val currentOnly = BookSearchNavigator.buildScanOrder(
            chapterCount = 6,
            scope = BookSearchScope.CurrentChapter,
            priorityChapterIndex = 4
        )
        assertEquals(listOf(4), currentOnly.toList())
    }

    @Test
    fun highlightSpecUsesDebouncedEffectiveQueryOnly() {
        val pendingDebounce = BookSearchState(query = "星辰", effectiveQuery = "", isSearching = true)
        assertEquals(BookSearchHighlight(), pendingDebounce.toHighlightSpec())

        val committed = pendingDebounce.copy(effectiveQuery = "星辰")
        assertEquals("星辰", committed.toHighlightSpec().query)
    }
}
