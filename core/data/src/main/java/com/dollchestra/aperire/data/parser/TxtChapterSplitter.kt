package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import java.util.regex.Pattern

internal object TxtChapterSplitter {

    const val MAX_TITLE_LENGTH = 50
    const val MAX_TITLE_UTF8_BYTES = MAX_TITLE_LENGTH * 4 + 32
    const val MAX_CHAPTER_BYTES = 64 * 1024L
    const val CHECKPOINT_INTERVAL_BYTES = 4 * 1024L

    private const val MAX_NO_SEP_TAIL_LENGTH = 16
    private const val TARGET_FALLBACK_CHUNK_BYTES = 40 * 1024L
    private const val TOC_BLOCK_MIN_RUN = 5
    private const val TOC_BLOCK_MAX_GAP_BYTES = 160L
    private const val TIER2_MIN_CANDIDATES = 3
    private const val TIER2_MIN_MEDIAN_GAP_BYTES = 600L
    private const val TIER2_MIN_COVERAGE_RATIO = 0.45
    private const val TIER2_MIN_ACCEPT_SCORE = 55.0

    private const val DECORATIVE_PREFIX =
        """(?:[☆★●◆◇■□※·•=*─—\-【\[（(]+[\s、.]*|(?:正文|VIP|免费)?卷?\s+)"""
    private const val VALID_TAIL_SEPARATORS = " \t\u3000:：、.-—·】]）)《「『|"
    private const val PROSE_PARTICLE_STARTERS = "里中的就被把是说看才也还已都正在给从向和与对为"
    private const val TRAILING_DECORATORS = " \t\u3000】]）)=*☆★●◆◇■□※·•─—"

    private val CHINESE_CHAPTER_PATTERN = Pattern.compile(
        """^$DECORATIVE_PREFIX?""" +
            """(第\s*([0-9０-９零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+)\s*[章节節回卷巻折篇編集幕部话話讲講])(.*)$"""
    )
    private val ENGLISH_CHAPTER_PATTERN = Pattern.compile(
        """^(?:[☆★●◆◇■□=*【\[（(]+\s*)?(""" +
            """(?:Chapter|Part|Book|Section|Act|Episode|Volume)\s+([0-9]+|[IVXLCDM]+)""" +
            """(?:$|[\s:：.\-—].{0,40})|(?:Prologue|Epilogue)(?:$|[\s:：\-—].{0,40}))$""",
        Pattern.CASE_INSENSITIVE
    )
    private val RUSSIAN_CHAPTER_PATTERN = Pattern.compile(
        """^(?:[☆★●◆◇■□=*【\[（(]+\s*)?(""" +
            """(?:Глава|Часть|Книга|Раздел|Том|Акт|Действие|Эпизод|Песнь)\s+([0-9]+|[IVXLCDM]+)""" +
            """(?:$|[\s:：.\-—].{0,40})|(?:Пролог|Эпилог|Предисловие|Послесловие|Введение|Заключение)(?:$|[\s:：.\-—].{0,40}))$""",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
    )
    private val SPECIAL_SECTION_PATTERN = Pattern.compile(
        """^(?:[☆★●◆◇■□※·•=*【\[（(]+[\s、.]*)?""" +
            """((?:楔子|序章|序幕|前言|引子|尾声|终章|終章|后记|後記|あとがき|まえがき|プロローグ|エピローグ|幕間|番外編|番外|外传|外伝|完本感言|大结局)""" +
            """(?:\s*([0-9０-９零〇一二两三四五六七八九十百]+))?|序言)(.*)$"""
    )
    private val TIER2_NUMERIC_DELIM_PATTERN = Pattern.compile(
        """^(?:[☆★●◆◇■□※·•]+[\s、.]*)?([0-9０-９]{1,4})\s*([.、:：\s])\s*(.*)$"""
    )
    private val TIER2_NUMERIC_BARE_PATTERN = Pattern.compile("""^([0-9０-９]{1,4})$""")
    private val TIER2_NUMERIC_BRACKET_PATTERN = Pattern.compile(
        """^[（(【\[]\s*([0-9０-９]{1,4})\s*[）)】\]](.*)$"""
    )
    private val TIER2_CHINESE_NUM_PATTERN = Pattern.compile(
        """^(?:[（(【\[]\s*([零〇一二两三四五六七八九十百千]+)\s*[）)】\]](.*)|""" +
            """([零〇一二两三四五六七八九十百千]+)\s*[、.．:：\s](.*))$"""
    )

    enum class CandidateFamily {
        Primary,
        NumericDelimited,
        NumericBare,
        NumericBracketed,
        ChineseNumeric,
    }

    data class CandidateMatch(
        val family: CandidateFamily,
        val title: String,
        val sequenceNumber: Int?,
        val byteOffset: Long = 0L,
        val cumWordsBefore: Long = 0L,
        val prevLineBlank: Boolean = false,
    )

    class BoundaryCheckpoints {
        private var offsets = LongArray(256)
        private var cumWords = LongArray(256)
        var size: Int = 0
            private set

        fun record(byteOffset: Long, words: Long) {
            if (size >= offsets.size) {
                offsets = offsets.copyOf(offsets.size * 2)
                cumWords = cumWords.copyOf(cumWords.size * 2)
            }
            offsets[size] = byteOffset
            cumWords[size] = words
            size++
        }

        fun findSplitIndex(startExclusive: Long, targetOffset: Long, endExclusive: Long): Int {
            if (size == 0) return -1
            var lo = 0
            var hi = size - 1
            var best = -1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val off = offsets[mid]
                when {
                    off <= startExclusive -> lo = mid + 1
                    off >= endExclusive -> hi = mid - 1
                    else -> {
                        best = mid
                        if (off <= targetOffset) lo = mid + 1 else hi = mid - 1
                    }
                }
            }
            if (best > 0 && offsets[best] > targetOffset && offsets[best - 1] > startExclusive) {
                val prevDiff = targetOffset - offsets[best - 1]
                val currDiff = offsets[best] - targetOffset
                if (prevDiff <= currDiff) return best - 1
            }
            return best
        }

        fun offsetAt(index: Int): Long = offsets[index]
        fun wordsAt(index: Int): Long = cumWords[index]
    }

    fun matchPrimaryTitle(line: String): String? =
        classifyPrimaryCandidate(line.trim())?.title

    fun resolveHeadingForFirstLine(line: String, expectedTitle: String?): String? {
        if (!expectedTitle.isNullOrBlank()) {
            val cleaned = cleanTitle(line)
            return if (line == expectedTitle || cleaned == expectedTitle) expectedTitle else null
        }
        return matchPrimaryTitle(line)
    }

    fun classifyPrimaryCandidate(trimmed: String): CandidateMatch? {
        if (trimmed.isEmpty() || trimmed.length > MAX_TITLE_LENGTH || !isPossibleChapterStart(trimmed[0])) {
            return null
        }
        matchChineseChapter(trimmed)?.let { return it }
        matchEnglishChapter(trimmed)?.let { return it }
        matchRussianChapter(trimmed)?.let { return it }
        return matchSpecialSection(trimmed)
    }

    fun classifyTier2Candidate(trimmed: String, prevLineBlank: Boolean): CandidateMatch? {
        if (trimmed.isEmpty() || trimmed.length > MAX_TITLE_LENGTH) return null
        if (prevLineBlank) {
            matchNumericBare(trimmed)?.let { return it }
        }
        matchNumericDelimited(trimmed)?.let { return it }
        matchNumericBracketed(trimmed)?.let { return it }
        return matchChineseNumeric(trimmed)
    }

    data class SplitChaptersResult(
        val chapters: List<Chapter>,
        val tocTree: List<TocNode>,
    )

    fun buildChapters(
        primaryRaw: List<CandidateMatch>,
        fallbackRaw: List<CandidateMatch>,
        firstContentOffset: Long,
        totalBytes: Long,
        totalWords: Long,
        checkpoints: BoundaryCheckpoints,
    ): SplitChaptersResult {
        val resolvedHeadings = resolveWinningHeadings(primaryRaw, fallbackRaw, totalBytes)
        val rawChapters = buildRawChapters(resolvedHeadings, firstContentOffset, totalBytes, totalWords)
        return splitOversizedChapters(rawChapters, resolvedHeadings.isNotEmpty(), checkpoints)
    }

    fun isPossibleChapterStart(c: Char): Boolean = when (c) {
        in '0'..'9', in '０'..'９',
        'C', 'c', 'P', 'p', 'B', 'b', 'S', 's', 'A', 'a', 'E', 'e', 'V', 'v',
        'А', 'а', 'В', 'в', 'Г', 'г', 'Д', 'д', 'З', 'з', 'К', 'к', 'П', 'п', 'Р', 'р', 'Т', 'т', 'Ч', 'ч', 'Э', 'э',
        '[', '(', '=', '-', '*',
        '第', '楔', '序', '尾', '番', '后', '後', '前', '引', '终', '終', '外', '完', '大', '正', '卷', '免', '幕',
        'あ', 'ま', 'プ', 'エ',
        '零', '〇', '一', '二', '两', '三', '四', '五', '六', '七', '八', '九', '十', '百', '千',
        '☆', '★', '●', '◆', '◇', '■', '□', '※', '·', '•', '─', '—', '【', '（' -> true
        else -> false
    }

    /** UTF-8 字节级首字预检：O(1) 拦截绝大多数非章节标题短行，免去 String 解码与正则匹配。 */
    fun isPossibleUtf8ChapterStart(bytes: ByteArray, offset: Int, end: Int): Boolean {
        val b0 = bytes[offset].toInt() and 0xFF
        if (b0 < 0x80) return isPossibleChapterStart(b0.toChar())
        if (b0 == 0xC2 && offset + 1 < end && (bytes[offset + 1].toInt() and 0xFF) == 0xB7) return true
        if ((b0 == 0xD0 || b0 == 0xD1) && offset + 1 < end) {
            val seq2 = (b0 shl 8) or (bytes[offset + 1].toInt() and 0xFF)
            return when (seq2) {
                0xD090, 0xD0B0, // А, а
                0xD092, 0xD0B2, // В, в
                0xD093, 0xD0B3, // Г, г
                0xD094, 0xD0B4, // Д, д
                0xD097, 0xD0B7, // З, з
                0xD09A, 0xD0BA, // К, к
                0xD09F, 0xD0BF, // П, п
                0xD0A0, 0xD180, // Р, р
                0xD0A2, 0xD182, // Т, т
                0xD0A7, 0xD187, // Ч, ч
                0xD0AD, 0xD18D -> true // Э, э
                else -> false
            }
        }
        if (offset + 2 >= end) return false
        val seq = (b0 shl 16) or ((bytes[offset + 1].toInt() and 0xFF) shl 8) or (bytes[offset + 2].toInt() and 0xFF)
        if (seq in 0xEFBC90..0xEFBC99) return true
        return when (seq) {
            0xE7ACAC, 0xE795AA, 0xE5BA8F, 0xE5B0BE, 0xE5908E, 0xE5BE8C, 0xE5898D, 0xE5BC95, 0xE6A594,
            0xE7BB88, 0xE7B582, 0xE5A496, 0xE5AE8C, 0xE5A4A7, 0xE6ADA3, 0xE58DB7, 0xE5858D, 0xE5B995,
            0xE38182, 0xE381BE, 0xE38397, 0xE382A8,
            0xE99BB6, 0xE38087, 0xE4B880, 0xE4BA8C, 0xE4B8A4, 0xE4B889, 0xE59B9B,
            0xE4BA94, 0xE585AD, 0xE4B883, 0xE585AB, 0xE4B99D, 0xE58D81, 0xE799BE, 0xE58D83,
            0xE29886, 0xE29885, 0xE2978F, 0xE29786, 0xE29787, 0xE296A0, 0xE296A1,
            0xE280BB, 0xE280A2, 0xE29480, 0xE28094, 0xE38090, 0xEFBC88 -> true
            else -> false
        }
    }

    private fun matchChineseChapter(trimmed: String): CandidateMatch? {
        val m = CHINESE_CHAPTER_PATTERN.matcher(trimmed)
        if (!m.matches() || !isValidHeadingTail(m.group(3).orEmpty())) return null
        val seq = parseChineseOrArabicNumber(m.group(2).orEmpty())
        return CandidateMatch(CandidateFamily.Primary, cleanTitle(trimmed), seq)
    }

    private fun matchEnglishChapter(trimmed: String): CandidateMatch? {
        val m = ENGLISH_CHAPTER_PATTERN.matcher(trimmed)
        if (!m.matches()) return null
        val title = cleanTitle(trimmed)
        if (endsWithProseSentencePunctuation(title)) return null
        val seq = m.group(2)?.let(::parseArabicOrRomanNumber)
        return CandidateMatch(CandidateFamily.Primary, title, seq)
    }

    private fun matchRussianChapter(trimmed: String): CandidateMatch? {
        val m = RUSSIAN_CHAPTER_PATTERN.matcher(trimmed)
        if (!m.matches()) return null
        val title = cleanTitle(trimmed)
        if (endsWithProseSentencePunctuation(title)) return null
        val seq = m.group(2)?.let(::parseArabicOrRomanNumber)
        return CandidateMatch(CandidateFamily.Primary, title, seq)
    }

    private fun matchSpecialSection(trimmed: String): CandidateMatch? {
        val m = SPECIAL_SECTION_PATTERN.matcher(trimmed)
        if (!m.matches()) return null
        val head = m.group(1).orEmpty()
        val tail = m.group(3).orEmpty()
        val validTail = if (head == "序言") {
            tail.trimEnd { it in TRAILING_DECORATORS }.isEmpty()
        } else {
            isValidSpecialTail(tail)
        }
        if (!validTail) return null
        val seq = m.group(2)?.let(::parseChineseOrArabicNumber)
        return CandidateMatch(CandidateFamily.Primary, cleanTitle(trimmed), seq)
    }

    private fun matchNumericBare(trimmed: String): CandidateMatch? {
        val m = TIER2_NUMERIC_BARE_PATTERN.matcher(trimmed)
        if (!m.matches()) return null
        val seq = parseFullOrHalfArabic(m.group(1).orEmpty()) ?: return null
        return CandidateMatch(CandidateFamily.NumericBare, trimmed, seq)
    }

    private fun matchNumericDelimited(trimmed: String): CandidateMatch? {
        val m = TIER2_NUMERIC_DELIM_PATTERN.matcher(trimmed)
        if (!m.matches()) return null
        val sep = m.group(2).orEmpty()
        val tail = m.group(3).orEmpty()
        val isDecimal = sep == "." && tail.isNotEmpty() && tail[0].isDigit()
        if (isDecimal || tail.length > 36 || endsWithProseSentencePunctuation(tail)) return null
        val seq = parseFullOrHalfArabic(m.group(1).orEmpty()) ?: return null
        return CandidateMatch(CandidateFamily.NumericDelimited, cleanTitle(trimmed), seq)
    }

    private fun matchNumericBracketed(trimmed: String): CandidateMatch? {
        val m = TIER2_NUMERIC_BRACKET_PATTERN.matcher(trimmed)
        if (!m.matches()) return null
        val tail = m.group(2).orEmpty().trim()
        if (tail.length > 36 || endsWithProseSentencePunctuation(tail)) return null
        val seq = parseFullOrHalfArabic(m.group(1).orEmpty()) ?: return null
        return CandidateMatch(CandidateFamily.NumericBracketed, cleanTitle(trimmed), seq)
    }

    private fun matchChineseNumeric(trimmed: String): CandidateMatch? {
        val m = TIER2_CHINESE_NUM_PATTERN.matcher(trimmed)
        if (!m.matches()) return null
        val numToken = m.group(1) ?: m.group(3).orEmpty()
        val tail = (m.group(2) ?: m.group(4)).orEmpty().trim()
        if (tail.length > 36 || endsWithProseSentencePunctuation(tail)) return null
        val seq = parseChineseOrArabicNumber(numToken) ?: return null
        return CandidateMatch(CandidateFamily.ChineseNumeric, cleanTitle(trimmed), seq)
    }

    private fun isValidHeadingTail(rawTail: String): Boolean {
        val cleanedTail = rawTail.trimEnd { it in TRAILING_DECORATORS }
        if (cleanedTail.isEmpty()) return true
        if (cleanedTail.length > 40) return false
        val first = cleanedTail[0]
        if (first in VALID_TAIL_SEPARATORS) {
            return !endsWithStrictProseBreak(cleanedTail)
        }
        val shortAndClean = cleanedTail.length <= MAX_NO_SEP_TAIL_LENGTH && first !in PROSE_PARTICLE_STARTERS
        return shortAndClean && !endsWithProseSentencePunctuation(cleanedTail)
    }

    private fun isValidSpecialTail(rawTail: String): Boolean {
        val cleanedTail = rawTail.trimEnd { it in TRAILING_DECORATORS }
        if (cleanedTail.isEmpty()) return true
        return cleanedTail.length <= 36 &&
            cleanedTail[0] in VALID_TAIL_SEPARATORS &&
            !endsWithStrictProseBreak(cleanedTail)
    }

    private fun endsWithStrictProseBreak(text: String): Boolean {
        val last = text.trimEnd().lastOrNull() ?: return false
        return last == '。' || last == '，' || last == '；' || last == ',' || last == ';'
    }

    private fun endsWithProseSentencePunctuation(text: String): Boolean {
        val last = text.trimEnd().lastOrNull() ?: return false
        return endsWithStrictProseBreak(text) || last == '”' || last == '’' || last == '…'
    }

    private fun cleanTitle(raw: String): String =
        raw.trim().trimEnd { it == '\r' || it == '\n' }

    private fun resolveWinningHeadings(
        primaryRaw: List<CandidateMatch>,
        fallbackRaw: List<CandidateMatch>,
        totalBytes: Long,
    ): List<CandidateMatch> {
        val primary = filterEmbeddedTocBlocks(primaryRaw, totalBytes)
        val primaryLargestGap = computeLargestGap(primary, totalBytes)
        val primaryCoversBook = primary.size >= 2 &&
            (totalBytes <= MAX_CHAPTER_BYTES || primaryLargestGap < totalBytes * 0.65)
        if (primaryCoversBook || (primary.size == 1 && totalBytes <= MAX_CHAPTER_BYTES)) {
            return primary
        }
        val winningTier2 = selectBestTier2Family(fallbackRaw, totalBytes)
        return when {
            winningTier2.isEmpty() -> primary
            primary.isEmpty() -> winningTier2
            else -> (primary + winningTier2).sortedBy { it.byteOffset }
        }
    }

    private fun filterEmbeddedTocBlocks(
        candidates: List<CandidateMatch>,
        totalBytes: Long,
    ): List<CandidateMatch> {
        if (candidates.size < TOC_BLOCK_MIN_RUN) return candidates
        val keep = BooleanArray(candidates.size) { true }
        var i = 0
        while (i < candidates.size) {
            var j = i
            while (j < candidates.size) {
                val nextOffset = if (j + 1 < candidates.size) candidates[j + 1].byteOffset else totalBytes
                if (nextOffset - candidates[j].byteOffset > TOC_BLOCK_MAX_GAP_BYTES) break
                j++
            }
            if (j - i >= TOC_BLOCK_MIN_RUN) {
                for (k in i until j) keep[k] = false
            }
            i = maxOf(j, i + 1)
        }
        return candidates.filterIndexed { idx, _ -> keep[idx] }
    }

    private fun computeLargestGap(headings: List<CandidateMatch>, totalBytes: Long): Long {
        if (headings.isEmpty()) return totalBytes
        var maxGap = headings[0].byteOffset
        for (i in 1 until headings.size) {
            val gap = headings[i].byteOffset - headings[i - 1].byteOffset
            if (gap > maxGap) maxGap = gap
        }
        return maxOf(maxGap, totalBytes - headings.last().byteOffset)
    }

    private fun selectBestTier2Family(
        candidates: List<CandidateMatch>,
        totalBytes: Long,
    ): List<CandidateMatch> {
        if (candidates.size < TIER2_MIN_CANDIDATES || totalBytes <= 0L) return emptyList()
        var bestScore = TIER2_MIN_ACCEPT_SCORE
        var bestList: List<CandidateMatch> = emptyList()

        for ((_, rawList) in candidates.groupBy { it.family }) {
            val list = filterEmbeddedTocBlocks(rawList, totalBytes)
            val score = scoreTier2Family(list, totalBytes)
            if (score >= bestScore) {
                bestScore = score
                bestList = list
            }
        }
        return bestList
    }

    private fun scoreTier2Family(list: List<CandidateMatch>, totalBytes: Long): Double {
        if (list.size < TIER2_MIN_CANDIDATES) return 0.0
        val coverage = (list.last().byteOffset - list.first().byteOffset).toDouble() / totalBytes.toDouble()
        if (coverage < TIER2_MIN_COVERAGE_RATIO) return 0.0

        val gaps = LongArray(list.size - 1) { i -> list[i + 1].byteOffset - list[i].byteOffset }
        gaps.sort()
        val medianGap = gaps[gaps.size / 2]
        if (medianGap < TIER2_MIN_MEDIAN_GAP_BYTES) return 0.0

        var monotonicPairs = 0
        var comparablePairs = 0
        for (i in 1 until list.size) {
            val prev = list[i - 1].sequenceNumber
            val curr = list[i].sequenceNumber
            if (prev != null && curr != null) {
                comparablePairs++
                if (curr in (prev + 1)..(prev + 3)) monotonicPairs++
            }
        }
        val monotonicity = if (comparablePairs > 0) monotonicPairs.toDouble() / comparablePairs else 0.0
        val blankRatio = list.count { it.prevLineBlank }.toDouble() / list.size
        val idealLenScore = when {
            medianGap in 2_000L..60_000L -> 20.0
            medianGap in 1_000L..120_000L -> 12.0
            else -> 4.0
        }
        return monotonicity * 50.0 + coverage * 25.0 + idealLenScore + blankRatio * 5.0
    }

    private fun buildRawChapters(
        headings: List<CandidateMatch>,
        firstContentOffset: Long,
        totalBytes: Long,
        totalWords: Long,
    ): List<Chapter> {
        if (headings.isEmpty()) {
            return listOf(
                Chapter(
                    bookId = 0L,
                    index = 0,
                    title = "序言",
                    startByteOffset = 0L,
                    byteLength = totalBytes,
                    resourcePath = "chapter_0.html",
                    charCount = totalWords,
                )
            )
        }

        val chapters = ArrayList<Chapter>(headings.size + 1)
        val firstHeading = headings[0]
        if (firstContentOffset in 0L until firstHeading.byteOffset) {
            chapters.add(
                Chapter(
                    bookId = 0L,
                    index = 0,
                    title = "序言",
                    startByteOffset = 0L,
                    byteLength = firstHeading.byteOffset,
                    resourcePath = "chapter_0.html",
                    charCount = firstHeading.cumWordsBefore,
                )
            )
        }

        for (i in headings.indices) {
            val h = headings[i]
            val startOffset = if (i == 0 && chapters.isEmpty()) 0L else h.byteOffset
            val startWords = if (i == 0 && chapters.isEmpty()) 0L else h.cumWordsBefore
            val endOffset = if (i + 1 < headings.size) headings[i + 1].byteOffset else totalBytes
            val endWords = if (i + 1 < headings.size) headings[i + 1].cumWordsBefore else totalWords
            val byteLen = (endOffset - startOffset).coerceAtLeast(0L)
            if (byteLen == 0L) continue
            val idx = chapters.size
            chapters.add(
                Chapter(
                    bookId = 0L,
                    index = idx,
                    title = h.title,
                    startByteOffset = startOffset,
                    byteLength = byteLen,
                    resourcePath = "chapter_${idx}.html",
                    charCount = (endWords - startWords).coerceAtLeast(0L),
                )
            )
        }
        return chapters
    }

    private fun splitOversizedChapters(
        rawChapters: List<Chapter>,
        hasDetectedHeadings: Boolean,
        checkpoints: BoundaryCheckpoints,
    ): SplitChaptersResult {
        if (rawChapters.none { it.byteLength > MAX_CHAPTER_BYTES }) {
            val toc = rawChapters.map { ch ->
                TocNode(id = "ch_${ch.index}", title = ch.title, level = 0, targetChapterIndex = ch.index)
            }
            return SplitChaptersResult(rawChapters, toc)
        }

        val result = ArrayList<Chapter>(rawChapters.size + 8)
        val tocNodes = ArrayList<TocNode>(rawChapters.size)
        for (ch in rawChapters) {
            val splitPoints = if (ch.byteLength > MAX_CHAPTER_BYTES) {
                collectChunkSplitPoints(ch.startByteOffset, ch.startByteOffset + ch.byteLength, checkpoints)
            } else {
                emptyList()
            }
            if (splitPoints.isEmpty()) {
                val idx = result.size
                val mapped = ch.copy(index = idx, resourcePath = "chapter_${idx}.html")
                result.add(mapped)
                tocNodes.add(TocNode(id = "ch_$idx", title = mapped.title, level = 0, targetChapterIndex = idx))
            } else {
                appendSplitChunks(result, tocNodes, ch, splitPoints, hasDetectedHeadings)
            }
        }
        return SplitChaptersResult(result, tocNodes)
    }

    private fun collectChunkSplitPoints(
        chStart: Long,
        chEnd: Long,
        checkpoints: BoundaryCheckpoints,
    ): List<Pair<Long, Long>> {
        val splitPoints = ArrayList<Pair<Long, Long>>()
        var cursor = chStart
        while (chEnd - cursor > MAX_CHAPTER_BYTES) {
            val cpIdx = checkpoints.findSplitIndex(cursor, cursor + TARGET_FALLBACK_CHUNK_BYTES, chEnd)
            val splitOffset = if (cpIdx >= 0) checkpoints.offsetAt(cpIdx) else -1L
            if (splitOffset <= cursor || splitOffset >= chEnd) break
            splitPoints.add(splitOffset to checkpoints.wordsAt(cpIdx))
            cursor = splitOffset
        }
        return splitPoints
    }

    private fun appendSplitChunks(
        out: MutableList<Chapter>,
        tocOut: MutableList<TocNode>,
        ch: Chapter,
        splitPoints: List<Pair<Long, Long>>,
        hasDetectedHeadings: Boolean,
    ) {
        val chEnd = ch.startByteOffset + ch.byteLength
        val totalParts = splitPoints.size + 1
        var prevOffset = ch.startByteOffset
        var prevWords = -1L
        var emittedWords = 0L
        for (part in 0 until totalParts) {
            val nextOffset = if (part < splitPoints.size) splitPoints[part].first else chEnd
            val partBytes = (nextOffset - prevOffset).coerceAtLeast(1L)
            val partWords = if (part < splitPoints.size) {
                val cum = splitPoints[part].second
                val w = if (prevWords >= 0L) (cum - prevWords).coerceAtLeast(0L)
                else ((ch.charCount * partBytes) / ch.byteLength.coerceAtLeast(1L)).coerceAtLeast(0L)
                prevWords = cum
                emittedWords += w
                w
            } else {
                (ch.charCount - emittedWords).coerceAtLeast(0L)
            }
            val partTitle = when {
                !hasDetectedHeadings -> "第 ${part + 1} 节"
                part == 0 -> ch.title
                else -> "${ch.title} (${part + 1})"
            }
            val idx = out.size
            out.add(
                Chapter(
                    bookId = 0L,
                    index = idx,
                    title = partTitle,
                    startByteOffset = prevOffset,
                    byteLength = partBytes,
                    resourcePath = "chapter_${idx}.html",
                    charCount = partWords,
                )
            )
            // Keep TOC clean for titled books by only indexing the logical chapter head;
            // retain synthetic section entries when the book has no detected headings.
            if (!hasDetectedHeadings || part == 0) {
                tocOut.add(TocNode(id = "ch_$idx", title = partTitle, level = 0, targetChapterIndex = idx))
            }
            prevOffset = nextOffset
        }
    }

    private fun parseFullOrHalfArabic(token: String): Int? {
        if (token.isEmpty()) return null
        var acc = 0
        for (c in token) {
            val d = when (c) {
                in '0'..'9' -> c - '0'
                in '０'..'９' -> c - '０'
                else -> return null
            }
            acc = acc * 10 + d
            if (acc > 100_000) return null
        }
        return acc
    }

    private fun parseArabicOrRomanNumber(token: String): Int? {
        parseFullOrHalfArabic(token)?.let { return it }
        var total = 0
        var prev = 0
        for (i in token.length - 1 downTo 0) {
            val v = romanDigitValue(token[i].uppercaseChar())
            if (v < 0) return null
            if (v < prev) total -= v else total += v
            prev = v
        }
        return total.takeIf { it > 0 }
    }

    private fun parseChineseOrArabicNumber(token: String): Int? {
        parseFullOrHalfArabic(token)?.let { return it }
        if (token.isEmpty()) return null
        var total = 0
        var section = 0
        var number = 0
        var seenAny = false
        for (c in token) {
            val digit = chineseDigitValue(c)
            if (digit >= 0) {
                number = digit
                seenAny = true
                continue
            }
            val unit = chineseUnitValue(c)
            if (unit < 0) return null
            seenAny = true
            if (unit == 10_000) {
                total += (section + number) * unit
                section = 0
                number = 0
            } else {
                val base = if (number == 0 && unit == 10 && section == 0) 1 else number
                section += base * unit
                number = 0
            }
        }
        return if (seenAny) total + section + number else null
    }

    private fun chineseDigitValue(c: Char): Int = when (c) {
        '零', '〇' -> 0
        '一', '壹' -> 1
        '二', '两', '贰' -> 2
        '三', '叁' -> 3
        '四', '肆' -> 4
        '五', '伍' -> 5
        '六', '陆' -> 6
        '七', '柒' -> 7
        '八', '捌' -> 8
        '九', '玖' -> 9
        else -> -1
    }

    private fun chineseUnitValue(c: Char): Int = when (c) {
        '十', '拾' -> 10
        '百', '佰' -> 100
        '千', '仟' -> 1000
        '万' -> 10_000
        else -> -1
    }

    private fun romanDigitValue(c: Char): Int = when (c) {
        'I' -> 1
        'V' -> 5
        'X' -> 10
        'L' -> 50
        'C' -> 100
        'D' -> 500
        'M' -> 1000
        else -> -1
    }
}
