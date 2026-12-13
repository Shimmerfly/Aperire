package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsModelsTest {

    @Test
    fun splitChapterBlocks_splitsCjkAndLatinSentencesWithExactOffsets() {
        val block0 = "“你好，世界！”他说。第二句？"
        val block1 = "Version 2.0 is ready. Let's read!"
        val segments = TtsSegmentSplitter.splitChapterBlocks(
            chapterIndex = 3,
            blocks = listOf(block0, "   ", "...", block1)
        )

        assertEquals(5, segments.size)

        assertEquals(0, segments[0].blockIndex)
        assertEquals("“你好，世界！”", segments[0].text)
        assertEquals(segments[0].text, block0.substring(segments[0].startOffset, segments[0].endOffset))

        assertEquals(0, segments[1].blockIndex)
        assertEquals("他说。", segments[1].text)
        assertEquals(segments[1].text, block0.substring(segments[1].startOffset, segments[1].endOffset))

        assertEquals(0, segments[2].blockIndex)
        assertEquals("第二句？", segments[2].text)
        assertEquals(segments[2].text, block0.substring(segments[2].startOffset, segments[2].endOffset))

        assertEquals(3, segments[3].blockIndex)
        assertEquals("Version 2.0 is ready.", segments[3].text)
        assertEquals(segments[3].text, block1.substring(segments[3].startOffset, segments[3].endOffset))

        assertEquals(3, segments[4].blockIndex)
        assertEquals("Let's read!", segments[4].text)
        assertEquals(segments[4].text, block1.substring(segments[4].startOffset, segments[4].endOffset))
    }

    @Test
    fun splitChapterBlocks_breaksLongUnpunctuatedSentenceWithinCustomMaxChars() {
        val longClause = "这是一个非常长的句子，".repeat(50)
        val systemSegments = TtsSegmentSplitter.splitChapterBlocks(
            chapterIndex = 0,
            blocks = listOf(longClause),
            maxSegmentChars = TtsSegmentSplitter.DEFAULT_MAX_SEGMENT_CHARS
        )
        val neuralSegments = TtsSegmentSplitter.splitChapterBlocks(
            chapterIndex = 0,
            blocks = listOf(longClause),
            maxSegmentChars = TtsSegmentSplitter.NEURAL_MAX_SEGMENT_CHARS
        )

        assertTrue(systemSegments.size > neuralSegments.size)
        assertTrue(systemSegments.all { it.text.length <= TtsSegmentSplitter.DEFAULT_MAX_SEGMENT_CHARS })
        assertTrue(neuralSegments.all { it.text.length <= TtsSegmentSplitter.NEURAL_MAX_SEGMENT_CHARS })
    }

    @Test
    fun splitChapterBlocks_preservesHighlightOffsetsWhenPreprocessed() {
        val block = "主角(しゅじんこう)说：“出发吧！”"
        val stripParens = TtsTextPreprocessor { raw -> raw.replace(Regex("\\([^)]*\\)"), "") }

        val segments = TtsSegmentSplitter.splitChapterBlocks(
            chapterIndex = 1,
            blocks = listOf(block),
            preprocessor = stripParens
        )

        assertEquals(1, segments.size)
        val seg = segments[0]
        assertEquals(block, seg.text)
        assertEquals(block, block.substring(seg.startOffset, seg.endOffset))
        assertEquals("主角说：“出发吧！”", seg.spokenText)
    }

    @Test
    fun findStartSegmentIndex_locatesMatchingBlockAndOffset() {
        val blocks = listOf("第一句。第二句。", "第三句。第四句。")
        val segments = TtsSegmentSplitter.splitChapterBlocks(1, blocks)

        assertEquals(0, TtsSegmentSplitter.findStartSegmentIndex(segments, 0, 0))
        assertEquals(1, TtsSegmentSplitter.findStartSegmentIndex(segments, 0, 5))
        assertEquals(2, TtsSegmentSplitter.findStartSegmentIndex(segments, 1, 0))
        assertEquals(3, TtsSegmentSplitter.findStartSegmentIndex(segments, 1, 5))
    }
}
