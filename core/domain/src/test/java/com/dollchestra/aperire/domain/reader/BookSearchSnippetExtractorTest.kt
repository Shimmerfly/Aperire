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

    @Test
    fun matcherNormalizesUnicodeYoSoftHyphenAccentNbspAndCaseExpansion() {
        val blocks = listOf(
            "В\u00A0ма\u00ADги\u00ADстра\u00ADту\u00ADре стоит Ёлка и за\u0301мок.",
            "NFD и\u0306 и e\u0301 встречаются в İstanbul city."
        )

        val nbspAndHyphen = BookSearchSnippetExtractor.findMatchesInBlocks(0, "Ch", blocks, "в магистратуре")
        assertEquals(1, nbspAndHyphen.size)
        val nbspHit = nbspAndHyphen[0]
        assertEquals(
            "В ма\u00ADги\u00ADстра\u00ADту\u00ADре",
            nbspHit.snippet.substring(nbspHit.matchStartInSnippet, nbspHit.matchEndInSnippet)
        )

        val yoFoldInsensitive = BookSearchSnippetExtractor.findMatchesInBlocks(0, "Ch", blocks, "елка")
        assertEquals(1, yoFoldInsensitive.size)
        val yoFoldSensitive = BookSearchSnippetExtractor.findMatchesInBlocks(
            0, "Ch", blocks, "Елка", options = BookSearchOptions(matchCase = true)
        )
        assertEquals(1, yoFoldSensitive.size)
        assertEquals(0, BookSearchMatcher.countMatchesInBlocks(blocks, "елка", BookSearchOptions(matchCase = true)))

        val stressWholeWord = BookSearchSnippetExtractor.findMatchesInBlocks(
            0, "Ch", blocks, "замок", options = BookSearchOptions(wholeWord = true)
        )
        assertEquals(1, stressWholeWord.size)
        val stressHit = stressWholeWord[0]
        assertEquals(
            "за\u0301мок",
            stressHit.snippet.substring(stressHit.matchStartInSnippet, stressHit.matchEndInSnippet)
        )

        assertEquals(1, BookSearchMatcher.countMatchesInBlocks(blocks, "й"))
        assertEquals(1, BookSearchMatcher.countMatchesInBlocks(blocks, "é"))

        val afterDottedI = BookSearchSnippetExtractor.findMatchesInBlocks(0, "Ch", blocks, "city")
        assertEquals(1, afterDottedI.size)
        assertEquals("city", afterDottedI[0].snippet.substring(afterDottedI[0].matchStartInSnippet, afterDottedI[0].matchEndInSnippet))
    }

    @Test
    fun extractWindowSnapsCyrillicWordBoundaries() {
        val source = "Длинное вступительное предложение перед важным словом магистратуре и его продолжением."
        val start = source.indexOf("магистратуре")
        val window = BookSearchSnippetExtractor.extractWindow(source, start, "магистратуре".length, leadingChars = 10, trailingChars = 12)
        assertEquals("магистратуре", window.text.substring(window.matchStart, window.matchEnd))
        assertTrue("Expected Cyrillic word boundary snap, got: ${window.text}", window.text.startsWith("\u2026словом"))
    }
}
