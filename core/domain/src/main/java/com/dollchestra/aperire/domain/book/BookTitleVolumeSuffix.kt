package com.dollchestra.aperire.domain.book

data class BookTitleVolumeSuffix(
    val body: String,
    val suffix: String,
    val needsSpaceBeforeSuffix: Boolean,
)

private const val MIN_TITLE_LENGTH = 4
private const val MIN_EXPLICIT_BODY_LENGTH = 2
private const val MIN_BARE_NUMBER_BODY_LENGTH = 3
private const val MAX_SUFFIX_LENGTH = 12

private val BRACKET_VOLUME_REGEX = Regex(
    """\s*([（(\[【「『])\s*(""" +
        """第\s*[一二三四五六七八九十百千万两零〇\d]+(?:\.\d)?\s*[卷册冊部集回话話篇]|""" +
        """[卷册冊部]\s*[一二三四五六七八九十百千万两零〇\d]+(?:\.\d)?|""" +
        """[上中下前后後终終][卷册冊部篇]?|""" +
        """外[传傳]|番外篇?|特别篇|特別篇|短篇集|完[结結]篇?|""" +
        """(?:[Vv]ol\.?|[Bb]ook|[Pp]art|[Pp]t\.?|#)\s*\d{1,3}(?:\.\d)?|""" +
        """[Vv]\d{1,3}(?:\.\d)?|""" +
        """\d{1,3}(?:\.\d)?""" +
        """)\s*([）)\]】」』])\s*$"""
)

private val CJK_VOLUME_REGEX = Regex(
    """(?:[\s\-–—_:：,，·]+|(?<=[\u4E00-\u9FFF\u3040-\u30FF\uAC00-\uD7AF~～!！?？》」』）)\]]))(?:""" +
        """(第\s*[一二三四五六七八九十百千万两零〇\d]+(?:\.\d)?\s*[卷册冊部集回话話篇]|""" +
        """[卷册冊部]\s*[一二三四五六七八九十百千万两零〇\d]+(?:\.\d)?|""" +
        """[上中下前后後终終][卷册冊部篇])""" +
        """)\s*$"""
)

private val SEPARATED_CJK_PART_REGEX = Regex(
    """[\s\-–—_:：,，·]+(上|中|下|外[传傳]|番外篇?|前篇|[后後]篇|特别篇|特別篇|短篇集|完[结結]篇)\s*$"""
)

private val LATIN_VOLUME_REGEX = Regex(
    """(?:[\s\-–—_:：,，·]+|(?<=[\u4E00-\u9FFF\u3040-\u30FF\uAC00-\uD7AF]))(""" +
        """(?:[Vv]ol\.?|[Bb]ook|[Pp]art|[Pp]t\.?|#)\s*\d{1,3}(?:\.\d)?|""" +
        """[Vv]\d{1,3}(?:\.\d)?""" +
        """)\s*$"""
)

private val TRAILING_NUMBER_REGEX = Regex(
    """[\s\-–—_:：·]+(\d{1,3}(?:\.\d)?)\s*$"""
)

private const val BODY_TRAILING_SEPARATORS = "-–—_:：,，·"

/**
 * 识别书名末尾的卷/册/编号后缀，仅用于溢出时保尾截断，保留原始展示写法。
 * 无法安全识别或主体过短时返回 `null`，调用方回退常规尾部截断。
 */
fun splitTrailingVolumeSuffix(title: String): BookTitleVolumeSuffix? {
    val trimmed = title.trim()
    if (trimmed.length < MIN_TITLE_LENGTH) return null

    BRACKET_VOLUME_REGEX.find(trimmed)?.let { match ->
        val open = match.groupValues[1]
        val inner = match.groupValues[2].trim()
        val close = match.groupValues[3]
        if (isMatchingBracketPair(open, close)) {
            val suffix = "$open$inner$close"
            return buildParts(
                rawBody = trimmed.substring(0, match.range.first),
                suffix = suffix,
                needsSpaceBeforeSuffix = false,
                minBodyLength = MIN_EXPLICIT_BODY_LENGTH,
            )
        }
    }

    CJK_VOLUME_REGEX.find(trimmed)?.let { match ->
        return buildParts(
            rawBody = trimmed.substring(0, match.range.first),
            suffix = match.groupValues[1].trim(),
            needsSpaceBeforeSuffix = true,
            minBodyLength = MIN_EXPLICIT_BODY_LENGTH,
        )
    }

    SEPARATED_CJK_PART_REGEX.find(trimmed)?.let { match ->
        return buildParts(
            rawBody = trimmed.substring(0, match.range.first),
            suffix = match.groupValues[1].trim(),
            needsSpaceBeforeSuffix = true,
            minBodyLength = MIN_EXPLICIT_BODY_LENGTH,
        )
    }

    LATIN_VOLUME_REGEX.find(trimmed)?.let { match ->
        return buildParts(
            rawBody = trimmed.substring(0, match.range.first),
            suffix = match.groupValues[1].trim(),
            needsSpaceBeforeSuffix = true,
            minBodyLength = MIN_EXPLICIT_BODY_LENGTH,
        )
    }

    TRAILING_NUMBER_REGEX.find(trimmed)?.let { match ->
        val rawBody = trimmed.substring(0, match.range.first)
        if (!rawBody.trimEnd().endsWith('第')) {
            return buildParts(
                rawBody = rawBody,
                suffix = match.groupValues[1].trim(),
                needsSpaceBeforeSuffix = true,
                minBodyLength = MIN_BARE_NUMBER_BODY_LENGTH,
            )
        }
    }

    return null
}

private fun buildParts(
    rawBody: String,
    suffix: String,
    needsSpaceBeforeSuffix: Boolean,
    minBodyLength: Int,
): BookTitleVolumeSuffix? {
    if (suffix.isEmpty() || suffix.length > MAX_SUFFIX_LENGTH) return null
    val body = rawBody.trimEnd { it.isWhitespace() || it in BODY_TRAILING_SEPARATORS }
    if (body.length < minBodyLength) return null
    return BookTitleVolumeSuffix(
        body = body,
        suffix = suffix,
        needsSpaceBeforeSuffix = needsSpaceBeforeSuffix,
    )
}

private fun isMatchingBracketPair(open: String, close: String): Boolean = when (open) {
    "(" -> close == ")"
    "（" -> close == "）"
    "[" -> close == "]"
    "【" -> close == "】"
    "「" -> close == "」"
    "『" -> close == "』"
    else -> false
}
