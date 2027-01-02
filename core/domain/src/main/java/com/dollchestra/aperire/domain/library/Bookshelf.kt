package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.extractOriginalDirectoryName
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import kotlinx.serialization.Serializable
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

private val WHITESPACE_REGEX = Regex("\\s+")
private const val SCORE_TITLE_EXACT = 120
private const val SCORE_TITLE_PREFIX = 100
private const val SCORE_TITLE_CONTAINS = 80
private const val SCORE_SUBTITLE_OR_ORIGINAL = 65
private const val SCORE_CREATOR_OR_SERIES_PREFIX = 60
private const val SCORE_CREATOR_OR_SERIES = 50
private const val SCORE_EXTENDED_METADATA = 35
private const val SCORE_FILE_OR_SYSTEM = 20
private const val DEFAULT_RECENT_SEARCH_LIMIT = 6
private const val DEFAULT_SEARCH_SUGGESTION_LIMIT = 4
private const val DEFAULT_SCOPE_BROWSE_SUGGESTION_LIMIT = 8

enum class BookshelfSearchScope {
    Title,
    Author,
    Illustrator,
    Series,
    Subject
}

enum class BookshelfReadingStatusFilter {
    Reading,
    Unread,
    Finished;

    val ruleValue: String
        get() = name.lowercase(Locale.ROOT)

    companion object {
        fun fromRuleValue(raw: String): BookshelfReadingStatusFilter? {
            val cleaned = raw.trim().lowercase(Locale.ROOT)
            return entries.firstOrNull { it.ruleValue == cleaned }
        }
    }
}

fun Book.resolveReadingStatus(progress: ReadingProgress?): BookshelfReadingStatusFilter {
    val readPercent = (progress?.readProgressPercent ?: 0f).coerceIn(0f, 1f)
    if (readPercent >= COMPLETED_PROGRESS_THRESHOLD) return BookshelfReadingStatusFilter.Finished
    val hasStarted = progress != null && (
        readPercent > 0f ||
            progress.resumeChapterIndex > 0 ||
            progress.resumeCharOffset > 0
        ) || lastReadAt > 0L
    return if (hasStarted) BookshelfReadingStatusFilter.Reading else BookshelfReadingStatusFilter.Unread
}

private val Book.isStreamOnlyOnlineBook: Boolean
    get() = resolveImportOrigin() == BookImportOrigin.OnlinePlugin && !hasLocalSource

/**
 * 解析书籍的实际物理文件格式。
 * 无本地文件的在线流式书仅持有入库占位扩展名，不计入实体文件格式维度。
 */
fun Book.resolveFileFormat(): BookFormat? {
    if (isStreamOnlyOnlineBook) return null
    val cleaned = format.trim().removePrefix(".")
    return if (cleaned.isEmpty()) null else BookFormat.fromExtension(cleaned)
}

enum class BookshelfSearchSuggestionKind {
    Author,
    Illustrator,
    Series,
    Subject
}

data class BookshelfSearchSuggestion(
    val kind: BookshelfSearchSuggestionKind,
    val value: String
)

data class BookshelfSearchEntityFilter(
    val kind: BookshelfSearchSuggestionKind,
    val value: String
)

data class BookshelfSearchFilter(
    val scope: BookshelfSearchScope? = null,
    val entities: List<BookshelfSearchEntityFilter> = emptyList(),
    val readingStatus: BookshelfReadingStatusFilter? = null,
    val format: BookFormat? = null,
    val origin: BookImportOrigin? = null
) {
    /** 仅统计会实际缩窄书库子集的筛选维度；单独切换搜索范围（无关键词）不触发过滤态。 */
    val hasFacetFilter: Boolean
        get() = entities.isNotEmpty() || readingStatus != null || format != null || origin != null

    val isActive: Boolean
        get() = scope != null || hasFacetFilter

    companion object {
        val EMPTY = BookshelfSearchFilter()
    }
}

data class BookshelfAvailableSearchFacets(
    val scopes: List<BookshelfSearchScope> = emptyList(),
    val readingStatuses: List<BookshelfReadingStatusFilter> = emptyList(),
    val formats: List<BookFormat> = emptyList(),
    val origins: List<BookImportOrigin> = emptyList(),
) {
    companion object {
        val EMPTY = BookshelfAvailableSearchFacets()
    }
}

/**
 * 执行 NFKC 归一化并转小写，按需叠加 CJK 异体字折叠以消除简繁与日文汉字差异。
 */
internal fun normalizeSearchText(
    text: String,
    mergeCjkVariants: Boolean = true
): String {
    if (text.isEmpty()) return ""
    val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
    return if (mergeCjkVariants) foldCjkVariants(normalized) else normalized
}

internal fun normalizeSearchField(
    text: String,
    mergeCjkVariants: Boolean = true
): String = collapseCjkAdjacentWhitespace(normalizeSearchText(text, mergeCjkVariants))

fun tokenizeSearchQuery(
    query: String,
    mergeCjkVariants: Boolean = true
): List<String> {
    val normalized = normalizeSearchText(query, mergeCjkVariants).trim()
    if (normalized.isEmpty()) return emptyList()
    return normalized.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
}

/**
 * 计算书籍对搜索词的相关性得分（0 表示未命中，分值越高越靠前）。
 *
 * 按空白分词执行多词 AND 匹配（NFKC 归一化 + 忽略大小写 + 可选 CJK 异体字折叠 + L3 双向别名等价），
 * 覆盖书名、原名、副标题、作者、系列、译者、插画师、出版社、主题标签、ISBN、格式、目录与原始文件名。
 */
fun Book.bookshelfSearchScore(
    query: String,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    scope: BookshelfSearchScope? = null
): Int {
    val terms = tokenizeSearchQuery(query, mergeCjkVariants)
    if (terms.isEmpty()) return 1
    return bookshelfSearchScore(terms, mergeCjkVariants, aliasIndex, scope)
}

fun Book.bookshelfSearchScore(
    normalizedTerms: List<String>,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    scope: BookshelfSearchScope? = null
): Int {
    if (normalizedTerms.isEmpty()) return 1

    if (scope != null) {
        return scopedSearchScore(normalizedTerms, scope, mergeCjkVariants, aliasIndex)
    }

    val normTitle = normalizeSearchField(title, mergeCjkVariants)
    val normOriginalTitle = originalTitle?.let { normalizeSearchField(it, mergeCjkVariants) }
    val normSubtitle = subtitle?.let { normalizeSearchField(it, mergeCjkVariants) }
    val normAuthorVariants = author?.let { aliasIndex.searchVariantsFor(GroupAliasScope.Author, it, mergeCjkVariants) }.orEmpty()
    val normSeriesVariants = series?.let { aliasIndex.searchVariantsFor(GroupAliasScope.Series, it, mergeCjkVariants) }.orEmpty()
    val normTranslator = translator?.let { normalizeSearchField(it, mergeCjkVariants) }
    val normIllustrator = illustrator?.let { normalizeSearchField(it, mergeCjkVariants) }
    val normPublisher = publisher?.let { normalizeSearchField(it, mergeCjkVariants) }
    val normSubjects = subjects?.let { normalizeSearchField(it, mergeCjkVariants) }
    val normIsbn = isbn?.let { normalizeSearchText(it, mergeCjkVariants = false) }
    val normFormat = resolveFileFormat()?.extension
    val normFileName = if (isStreamOnlyOnlineBook) "" else normalizeSearchField(originalFileName, mergeCjkVariants)
    val normDirectory = extractOriginalDirectoryName()?.let { normalizeSearchField(it, mergeCjkVariants) }

    var totalScore = 0
    for (term in normalizedTerms) {
        val termScore = when {
            normTitle == term -> SCORE_TITLE_EXACT
            normTitle.startsWith(term) -> SCORE_TITLE_PREFIX
            normTitle.contains(term) -> SCORE_TITLE_CONTAINS
            normOriginalTitle?.contains(term) == true || normSubtitle?.contains(term) == true ->
                SCORE_SUBTITLE_OR_ORIGINAL
            normAuthorVariants.any { it.startsWith(term) } || normSeriesVariants.any { it.startsWith(term) } ->
                SCORE_CREATOR_OR_SERIES_PREFIX
            normAuthorVariants.any { it.contains(term) } || normSeriesVariants.any { it.contains(term) } ->
                SCORE_CREATOR_OR_SERIES
            normTranslator?.contains(term) == true ||
                normIllustrator?.contains(term) == true ||
                normPublisher?.contains(term) == true ||
                normSubjects?.contains(term) == true -> SCORE_EXTENDED_METADATA
            normFileName.contains(term) ||
                normDirectory?.contains(term) == true ||
                normIsbn?.contains(term) == true ||
                normFormat == term -> SCORE_FILE_OR_SYSTEM
            else -> return 0
        }
        totalScore += termScore
    }
    return totalScore
}

private fun Book.scopedSearchScore(
    normalizedTerms: List<String>,
    scope: BookshelfSearchScope,
    mergeCjkVariants: Boolean,
    aliasIndex: GroupAliasIndex
): Int {
    return when (scope) {
        BookshelfSearchScope.Title -> {
            val normTitle = normalizeSearchField(title, mergeCjkVariants)
            val normOriginalTitle = originalTitle?.let { normalizeSearchField(it, mergeCjkVariants) }
            val normSubtitle = subtitle?.let { normalizeSearchField(it, mergeCjkVariants) }
            scoreTerms(normalizedTerms) { term ->
                when {
                    normTitle == term -> SCORE_TITLE_EXACT
                    normTitle.startsWith(term) -> SCORE_TITLE_PREFIX
                    normTitle.contains(term) -> SCORE_TITLE_CONTAINS
                    normOriginalTitle == term || normSubtitle == term -> SCORE_TITLE_PREFIX
                    normOriginalTitle?.contains(term) == true || normSubtitle?.contains(term) == true ->
                        SCORE_SUBTITLE_OR_ORIGINAL
                    else -> 0
                }
            }
        }
        BookshelfSearchScope.Author -> {
            val rawCandidates = buildList {
                addAll(authors)
                author?.trim()?.takeIf { it.isNotEmpty() && it !in authors }?.let(::add)
            }
            val variants = rawCandidates
                .flatMap { aliasIndex.searchVariantsFor(GroupAliasScope.Author, it, mergeCjkVariants) }
                .distinct()
            scoreCandidateVariants(normalizedTerms, variants)
        }
        BookshelfSearchScope.Illustrator -> {
            val candidates = buildList {
                illustrators.forEach { part ->
                    val normalized = normalizeSearchField(part, mergeCjkVariants)
                    if (normalized.isNotEmpty()) add(normalized)
                }
                illustrator?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
                    val normalized = normalizeSearchField(raw, mergeCjkVariants)
                    if (normalized.isNotEmpty()) add(normalized)
                }
            }.distinct()
            if (candidates.isEmpty()) return 0
            scoreCandidateVariants(normalizedTerms, candidates)
        }
        BookshelfSearchScope.Series -> {
            val variants = series
                ?.let { aliasIndex.searchVariantsFor(GroupAliasScope.Series, it, mergeCjkVariants) }
                .orEmpty()
            scoreCandidateVariants(normalizedTerms, variants)
        }
        BookshelfSearchScope.Subject -> {
            val candidates = subjectList
                .map { normalizeSearchField(it, mergeCjkVariants) }
                .filter { it.isNotEmpty() }
            scoreCandidateVariants(normalizedTerms, candidates)
        }
    }
}

private fun scoreCandidateVariants(
    normalizedTerms: List<String>,
    candidates: List<String>
): Int {
    if (candidates.isEmpty()) return 0
    return scoreTerms(normalizedTerms) { term ->
        when {
            candidates.any { it == term } -> SCORE_TITLE_EXACT
            candidates.any { it.startsWith(term) } -> SCORE_TITLE_PREFIX
            candidates.any { it.contains(term) } -> SCORE_TITLE_CONTAINS
            else -> 0
        }
    }
}

private inline fun scoreTerms(
    normalizedTerms: List<String>,
    scoreOf: (String) -> Int
): Int {
    var total = 0
    for (term in normalizedTerms) {
        val score = scoreOf(term)
        if (score <= 0) return 0
        total += score
    }
    return total
}

fun Book.matchesBookshelfQuery(
    query: String,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    scope: BookshelfSearchScope? = null
): Boolean = bookshelfSearchScore(query, mergeCjkVariants, aliasIndex, scope) > 0

fun Book.matchesSearchFilter(
    filter: BookshelfSearchFilter,
    progress: ReadingProgress?,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    resolvedReadingStatus: BookshelfReadingStatusFilter? = null
): Boolean {
    if (!filter.hasFacetFilter) return true

    for (entity in filter.entities) {
        if (!matchesEntityFilter(entity, mergeCjkVariants, aliasIndex)) return false
    }

    return matchesDiscreteSearchFacets(
        filter = filter,
        progress = progress,
        resolvedReadingStatus = resolvedReadingStatus
    )
}

fun Book.matchesSearchEntityFilters(
    entities: List<BookshelfSearchEntityFilter>,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY
): Boolean {
    for (entity in entities) {
        if (!matchesEntityFilter(entity, mergeCjkVariants, aliasIndex)) return false
    }
    return true
}

fun Book.matchesDiscreteSearchFacets(
    filter: BookshelfSearchFilter,
    progress: ReadingProgress? = null,
    resolvedReadingStatus: BookshelfReadingStatusFilter? = null
): Boolean {
    filter.format?.let { expectedFormat ->
        if (resolveFileFormat() != expectedFormat) return false
    }

    filter.origin?.let { expectedOrigin ->
        if (resolveImportOrigin() != expectedOrigin) return false
    }

    filter.readingStatus?.let { expectedStatus ->
        val actualStatus = resolvedReadingStatus ?: resolveReadingStatus(progress)
        if (actualStatus != expectedStatus) return false
    }

    return true
}

private fun Book.matchesEntityFilter(
    entity: BookshelfSearchEntityFilter,
    mergeCjkVariants: Boolean,
    aliasIndex: GroupAliasIndex
): Boolean {
    val targetKey = resolveEntityFilterKey(entity, mergeCjkVariants, aliasIndex)
    if (targetKey.isEmpty()) return true
    return when (entity.kind) {
        BookshelfSearchSuggestionKind.Author -> {
            authors.any { name ->
                aliasIndex.resolveGroupIdentity(GroupAliasScope.Author, name, mergeCjkVariants).key == targetKey
            } || author?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
                aliasIndex.resolveGroupIdentity(GroupAliasScope.Author, raw, mergeCjkVariants).key == targetKey
            } == true
        }
        BookshelfSearchSuggestionKind.Series -> {
            val raw = series?.trim().orEmpty()
            raw.isNotEmpty() && aliasIndex.resolveGroupIdentity(GroupAliasScope.Series, raw, mergeCjkVariants).key == targetKey
        }
        BookshelfSearchSuggestionKind.Illustrator -> {
            illustrators.any { normalizeSearchField(it, mergeCjkVariants) == targetKey } ||
                illustrator?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
                    normalizeSearchField(raw, mergeCjkVariants) == targetKey
                } == true
        }
        BookshelfSearchSuggestionKind.Subject -> {
            subjectList.any { normalizeSearchField(it, mergeCjkVariants) == targetKey }
        }
    }
}

private fun resolveEntityFilterKey(
    entity: BookshelfSearchEntityFilter,
    mergeCjkVariants: Boolean,
    aliasIndex: GroupAliasIndex
): String {
    val trimmed = entity.value.trim()
    if (trimmed.isEmpty()) return ""
    return when (entity.kind) {
        BookshelfSearchSuggestionKind.Author ->
            aliasIndex.resolveGroupIdentity(GroupAliasScope.Author, trimmed, mergeCjkVariants).key
        BookshelfSearchSuggestionKind.Series ->
            aliasIndex.resolveGroupIdentity(GroupAliasScope.Series, trimmed, mergeCjkVariants).key
        BookshelfSearchSuggestionKind.Illustrator,
        BookshelfSearchSuggestionKind.Subject ->
            normalizeSearchField(trimmed, mergeCjkVariants)
    }
}

/**
 * 向筛选条件中追加或替换具名实体。
 * 单值维度（作者、系列）替换旧值以避免恒空交集；多值维度（标签、插画）支持 AND 叠加并按归一化键去重。
 */
fun BookshelfSearchFilter.withEntityFilter(
    entity: BookshelfSearchEntityFilter,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY
): BookshelfSearchFilter {
    val cleaned = entity.value.trim()
    if (cleaned.isEmpty()) return this
    val normalizedEntity = entity.copy(value = cleaned)
    val targetKey = resolveEntityFilterKey(normalizedEntity, mergeCjkVariants, aliasIndex)
    if (targetKey.isEmpty()) return this

    val isSingleValueKind = normalizedEntity.kind == BookshelfSearchSuggestionKind.Author ||
        normalizedEntity.kind == BookshelfSearchSuggestionKind.Series
    val updated = buildList {
        var replaced = false
        for (existing in entities) {
            val existingKey = resolveEntityFilterKey(existing, mergeCjkVariants, aliasIndex)
            val sameIdentity = existing.kind == normalizedEntity.kind && existingKey == targetKey
            val sameSingleKind = isSingleValueKind && existing.kind == normalizedEntity.kind
            if (sameIdentity || sameSingleKind) {
                if (!replaced) {
                    add(normalizedEntity)
                    replaced = true
                }
            } else {
                add(existing)
            }
        }
        if (!replaced) add(normalizedEntity)
    }
    return copy(entities = updated)
}

fun BookshelfSearchFilter.withoutEntityFilter(
    entity: BookshelfSearchEntityFilter,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY
): BookshelfSearchFilter {
    val targetKey = resolveEntityFilterKey(entity, mergeCjkVariants, aliasIndex)
    val updated = entities.filterNot { existing ->
        existing.kind == entity.kind &&
            resolveEntityFilterKey(existing, mergeCjkVariants, aliasIndex) == targetKey
    }
    return if (updated.size == entities.size) this else copy(entities = updated)
}

/**
 * 提取搜索候选实体：
 * - 输入非空时，从已命中书目中提取匹配的作者、系列、标签与插画师建议（受 [scope] 约束，排除与当前输入完全等价或已锁定的项）；
 * - 输入为空且 [scope] 指定了实体维度（作者/插画/系列/标签）时，返回该维度的高频浏览候选（排除已锁定项）。
 */
fun buildBookshelfSearchSuggestions(
    matchedBooks: List<Book>,
    query: String,
    limit: Int? = null,
    mergeCjkVariants: Boolean = true,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    preferSimplifiedDisplay: Boolean = isDefaultLocaleSimplifiedChinese(),
    scope: BookshelfSearchScope? = null,
    excludedEntities: List<BookshelfSearchEntityFilter> = emptyList()
): List<BookshelfSearchSuggestion> {
    if (matchedBooks.isEmpty()) return emptyList()
    val terms = tokenizeSearchQuery(query, mergeCjkVariants)
    val isBrowseMode = terms.isEmpty()
    val effectiveLimit = limit ?: if (isBrowseMode) {
        DEFAULT_SCOPE_BROWSE_SUGGESTION_LIMIT
    } else {
        DEFAULT_SEARCH_SUGGESTION_LIMIT
    }
    if (effectiveLimit <= 0) return emptyList()

    val targetKinds = when (scope) {
        null -> if (isBrowseMode) emptyList() else listOf(
            BookshelfSearchSuggestionKind.Author,
            BookshelfSearchSuggestionKind.Series,
            BookshelfSearchSuggestionKind.Subject,
            BookshelfSearchSuggestionKind.Illustrator
        )
        BookshelfSearchScope.Title -> emptyList()
        BookshelfSearchScope.Author -> listOf(BookshelfSearchSuggestionKind.Author)
        BookshelfSearchScope.Illustrator -> listOf(BookshelfSearchSuggestionKind.Illustrator)
        BookshelfSearchScope.Series -> listOf(BookshelfSearchSuggestionKind.Series)
        BookshelfSearchScope.Subject -> listOf(BookshelfSearchSuggestionKind.Subject)
    }
    if (targetKinds.isEmpty()) return emptyList()

    val normalizedQuery = normalizeSearchField(query, mergeCjkVariants)
    val suggestions = mutableListOf<BookshelfSearchSuggestion>()
    val seenKeys = HashSet<String>()
    val excludedByKind: Map<BookshelfSearchSuggestionKind, Set<String>> =
        if (excludedEntities.isEmpty()) {
            emptyMap()
        } else {
            excludedEntities.groupBy(
                keySelector = { it.kind },
                valueTransform = { resolveEntityFilterKey(it, mergeCjkVariants, aliasIndex) }
            ).mapValues { (_, keys) -> keys.filterTo(HashSet()) { it.isNotEmpty() } }
        }

    fun collectAliasScoped(kind: BookshelfSearchSuggestionKind, aliasScope: GroupAliasScope, rawValues: Sequence<String?>) {
        val excludedKeys = excludedByKind[kind].orEmpty()
        val bucketValues = LinkedHashMap<String, MutableList<String>>()
        val canonicalOverrideByKey = HashMap<String, String>()
        for (raw in rawValues) {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) continue
            val identity = aliasIndex.resolveGroupIdentity(aliasScope, trimmed, mergeCjkVariants)
            if (identity.key.isEmpty() || identity.key in seenKeys || identity.key in excludedKeys) continue
            val searchVariants = aliasIndex.searchVariantsFor(aliasScope, trimmed, mergeCjkVariants)
            if (!isBrowseMode) {
                if (searchVariants.any { it == normalizedQuery }) continue
                if (terms.none { term -> searchVariants.any { it.contains(term) } }) continue
            }
            bucketValues.getOrPut(identity.key) { mutableListOf() }.add(trimmed)
            identity.canonicalNameOverride?.let { canonicalOverrideByKey.putIfAbsent(identity.key, it) }
        }
        bucketValues.entries
            .sortedByDescending { it.value.size }
            .forEach { (groupKey, values) ->
                if (suggestions.size >= effectiveLimit) return
                seenKeys.add(groupKey)
                val display = canonicalOverrideByKey[groupKey]
                    ?: resolveCanonicalGroupName(values, preferSimplifiedScript = preferSimplifiedDisplay)
                suggestions.add(BookshelfSearchSuggestion(kind, display))
            }
    }

    fun collectPlainValues(kind: BookshelfSearchSuggestionKind, rawValues: Sequence<String>) {
        val excludedKeys = excludedByKind[kind].orEmpty()
        val bucketValues = LinkedHashMap<String, MutableList<String>>()
        for (raw in rawValues) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            val key = normalizeSearchField(trimmed, mergeCjkVariants)
            if (key.isEmpty() || key in seenKeys || key in excludedKeys) continue
            if (!isBrowseMode) {
                if (key == normalizedQuery) continue
                if (terms.none { term -> key.contains(term) }) continue
            }
            bucketValues.getOrPut(key) { mutableListOf() }.add(trimmed)
        }
        bucketValues.entries
            .sortedByDescending { it.value.size }
            .forEach { (key, values) ->
                if (suggestions.size >= effectiveLimit) return
                seenKeys.add(key)
                val display = resolveCanonicalGroupName(values, preferSimplifiedScript = preferSimplifiedDisplay)
                suggestions.add(BookshelfSearchSuggestion(kind, display))
            }
    }

    for (kind in targetKinds) {
        if (suggestions.size >= effectiveLimit) break
        when (kind) {
            BookshelfSearchSuggestionKind.Author -> collectAliasScoped(
                kind = kind,
                aliasScope = GroupAliasScope.Author,
                rawValues = matchedBooks.asSequence().flatMap { it.authors.asSequence() }
            )
            BookshelfSearchSuggestionKind.Series -> collectAliasScoped(
                kind = kind,
                aliasScope = GroupAliasScope.Series,
                rawValues = matchedBooks.asSequence().map { it.series }
            )
            BookshelfSearchSuggestionKind.Subject -> collectPlainValues(
                kind = kind,
                rawValues = matchedBooks.asSequence().flatMap { it.subjectList.asSequence() }
            )
            BookshelfSearchSuggestionKind.Illustrator -> collectPlainValues(
                kind = kind,
                rawValues = matchedBooks.asSequence().flatMap { it.illustrators.asSequence() }
            )
        }
    }
    return suggestions
}

/**
 * 推导书库中可供筛选的搜索范围列表：书名始终可用，其余元数据维度仅在书库存在非空值时露出。
 */
fun resolveAvailableSearchScopes(books: List<Book>): List<BookshelfSearchScope> {
    if (books.isEmpty()) return emptyList()
    var hasAuthor = false
    var hasIllustrator = false
    var hasSeries = false
    var hasSubject = false
    for (book in books) {
        if (!hasAuthor && book.authors.isNotEmpty()) hasAuthor = true
        if (!hasIllustrator && book.illustrators.isNotEmpty()) hasIllustrator = true
        if (!hasSeries && !book.series.isNullOrBlank()) hasSeries = true
        if (!hasSubject && book.subjectList.isNotEmpty()) hasSubject = true
        if (hasAuthor && hasIllustrator && hasSeries && hasSubject) break
    }
    return buildList {
        add(BookshelfSearchScope.Title)
        if (hasAuthor) add(BookshelfSearchScope.Author)
        if (hasIllustrator) add(BookshelfSearchScope.Illustrator)
        if (hasSeries) add(BookshelfSearchScope.Series)
        if (hasSubject) add(BookshelfSearchScope.Subject)
    }
}

/**
 * 基于当前书集与已激活条件推导真实可选搜索维度（Disjunctive Faceting）：
 * 计算单个离散维度的候选集时仅施加其余维度与关键词/实体约束，既屏蔽当前子集下必然为空的无效选项，
 * 又保留同维度内的直接切换能力。
 */
fun resolveAvailableSearchFacets(
    scopeBooks: List<Book>,
    candidateBooks: List<Book> = scopeBooks,
    filter: BookshelfSearchFilter = BookshelfSearchFilter.EMPTY,
    readingStatusByBookId: Map<Long, BookshelfReadingStatusFilter> = emptyMap(),
): BookshelfAvailableSearchFacets {
    val scopes = resolveAvailableSearchScopes(scopeBooks)
    if (candidateBooks.isEmpty()) {
        return BookshelfAvailableSearchFacets(scopes = scopes)
    }

    var statusMask = 0
    var formatMask = 0
    var originMask = 0
    val selectedStatus = filter.readingStatus
    val selectedFormat = filter.format
    val selectedOrigin = filter.origin

    for (book in candidateBooks) {
        val status = readingStatusByBookId[book.id] ?: book.resolveReadingStatus(null)
        val format = book.resolveFileFormat()
        val origin = book.resolveImportOrigin()

        val statusMatches = selectedStatus == null || status == selectedStatus
        val formatMatches = selectedFormat == null || format == selectedFormat
        val originMatches = selectedOrigin == null || origin == selectedOrigin

        if (formatMatches && originMatches) {
            statusMask = statusMask or (1 shl status.ordinal)
        }
        if (statusMatches && originMatches && format != null) {
            formatMask = formatMask or (1 shl format.ordinal)
        }
        if (statusMatches && formatMatches) {
            originMask = originMask or (1 shl origin.ordinal)
        }
    }

    return BookshelfAvailableSearchFacets(
        scopes = scopes,
        readingStatuses = BookshelfReadingStatusFilter.entries.filter { (statusMask and (1 shl it.ordinal)) != 0 },
        formats = BookFormat.entries.filter { (formatMask and (1 shl it.ordinal)) != 0 },
        origins = BookImportOrigin.entries.filter { (originMask and (1 shl it.ordinal)) != 0 },
    )
}

fun appendRecentSearchQuery(
    history: List<String>,
    rawQuery: String,
    maxSize: Int = DEFAULT_RECENT_SEARCH_LIMIT
): List<String> {
    val cleaned = rawQuery.trim().replace(WHITESPACE_REGEX, " ")
    if (cleaned.isEmpty() || maxSize <= 0) return history
    val targetNorm = normalizeSearchText(cleaned)
    val filtered = history.filterNot { normalizeSearchText(it) == targetNorm }
    return (listOf(cleaned) + filtered).take(maxSize)
}

/**
 * 自定义分类实体。
 */
data class Category(
    val id: Long = 0,
    val name: String,
    val displayOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val autoRule: CategoryAutoRule? = null,
    val updatedAt: Long = 0L
) {
    val hasActiveAutoRule: Boolean
        get() = autoRule?.isActive == true

    companion object {
        fun sanitizeName(raw: String): String =
            raw.replace("\n", "").replace("\r", "").trim()
    }
}

/**
 * 书籍与自定义书架分类之间的领域绑定关系。
 */
data class BookCategoryBinding(
    val bookId: Long,
    val categoryId: Long
)

/**
 * 书架顶部分类过滤胶囊密封类型体系。
 */
sealed interface BookshelfCategory {
    val key: String

    data object All : BookshelfCategory {
        override val key: String = "all"
    }

    data class Custom(
        val id: Long,
        val name: String
    ) : BookshelfCategory {
        override val key: String = "$PREFIX$id"

        companion object {
            const val PREFIX = "custom:"

            fun parseIdOrNull(categoryKey: String?): Long? {
                val key = categoryKey?.trim() ?: return null
                if (!key.startsWith(PREFIX)) return null
                return key.removePrefix(PREFIX).toLongOrNull()
            }
        }
    }

    companion object {
        val BUILT_IN: List<BookshelfCategory> = listOf(All)
    }
}

/**
 * 书架视图分组模式。
 */
@Serializable
enum class BookshelfGroupBy {
    None,
    Author,
    Series,
    Subject,
    Directory,
    Origin,
    CoverHue;

    val isRoamOnly: Boolean
        get() = this == CoverHue

    fun availableSubGroups(): List<BookshelfGroupBy> {
        if (this == None || isRoamOnly) return emptyList()
        return entries.filter { it != this && !it.isRoamOnly }
    }

    fun isCarouselFallbackEligible(): Boolean =
        this == Author || this == Directory

    companion object {
        fun availableFor(viewMode: BookshelfViewMode): List<BookshelfGroupBy> = when (viewMode) {
            BookshelfViewMode.Roam -> entries
            BookshelfViewMode.Grid,
            BookshelfViewMode.List -> entries.filterNot { it.isRoamOnly }
        }
    }
}

fun BookshelfGroupBy.orNoneIfRoamOnly(): BookshelfGroupBy =
    if (isRoamOnly) BookshelfGroupBy.None else this

/**
 * 二级分组在一级分组内的呈现方式。
 */
@Serializable
enum class BookshelfSubGroupStyle {
    Section,
    Folder
}

fun sanitizeSubGroupBy(primary: BookshelfGroupBy, sub: BookshelfGroupBy): BookshelfGroupBy {
    if (primary == BookshelfGroupBy.None || primary.isRoamOnly) return BookshelfGroupBy.None
    return if (sub == primary || sub.isRoamOnly) BookshelfGroupBy.None else sub
}

/**
 * 书架视图展示模式。
 */
@Serializable
enum class BookshelfViewMode {
    Grid,
    List,
    Roam
}

/**
 * 漫游视图画布边界模式。
 */
@Serializable
enum class BookshelfRoamCanvasMode {
    Infinite,
    Finite
}

/**
 * 书架网格卡片标题区展示方式。
 */
@Serializable
enum class BookshelfGridTitleDisplay {
    CoverOnly,
    SingleLine,
    TwoLines
}

/**
 * 书架列表卡片行高与信息密度。
 */
@Serializable
enum class BookshelfListDensity {
    Standard,
    Compact
}

/**
 * 书架列表条目容器外观。
 */
@Serializable
enum class BookshelfListStyle {
    Card,
    Flat
}

/**
 * 书架网格卡片阅读进度展示方式。
 */
@Serializable
enum class BookshelfGridProgressStyle {
    Hidden,
    Ring,
    BottomBar,
    Badge;

    val isVisible: Boolean
        get() = this != Hidden
}

/**
 * 书架列表卡片阅读进度展示方式。
 */
@Serializable
enum class BookshelfListProgressStyle {
    Hidden,
    LinearBar,
    Ring,
    Badge;

    val isVisible: Boolean
        get() = this != Hidden
}

/**
 * 默认排序依据。
 */
@Serializable
enum class BookshelfSortBy {
    Title,
    FileName,
    Author,
    Series,
    DateAdded,
    PublishDate,
    LastRead,
    ReadingProgress,
    WordCount,
    FileSize
}

/**
 * 排序升降序。
 */
@Serializable
enum class BookshelfSortOrder {
    Descending,
    Ascending,
    Random,
}

/**
 * 单个书架分类独立记忆的视图与排序配置。
 */
@Serializable
data class BookshelfCategoryViewConfig(
    val viewMode: BookshelfViewMode = BookshelfViewMode.Grid,
    val groupBy: BookshelfGroupBy = BookshelfGroupBy.None,
    val subGroupBy: BookshelfGroupBy = BookshelfGroupBy.None,
    val subGroupStyle: BookshelfSubGroupStyle = BookshelfSubGroupStyle.Section,
    val sortBy: BookshelfSortBy = BookshelfSortBy.DateAdded,
    val sortOrder: BookshelfSortOrder = BookshelfSortOrder.Descending,
    val roamGroupBy: BookshelfGroupBy? = null,
    val roamSubGroupBy: BookshelfGroupBy? = null,
    val roamSortBy: BookshelfSortBy? = null,
    val roamSortOrder: BookshelfSortOrder? = null,
) {
    val effectiveGroupBy: BookshelfGroupBy
        get() = if (viewMode == BookshelfViewMode.Roam) {
            roamGroupBy ?: groupBy.orNoneIfRoamOnly()
        } else {
            groupBy.orNoneIfRoamOnly()
        }

    val effectiveSubGroupBy: BookshelfGroupBy
        get() = if (viewMode == BookshelfViewMode.Roam) {
            sanitizeSubGroupBy(effectiveGroupBy, roamSubGroupBy ?: subGroupBy)
        } else {
            sanitizeSubGroupBy(effectiveGroupBy, subGroupBy)
        }

    val effectiveSortBy: BookshelfSortBy
        get() = if (viewMode == BookshelfViewMode.Roam) roamSortBy ?: sortBy else sortBy

    val effectiveSortOrder: BookshelfSortOrder
        get() = if (viewMode == BookshelfViewMode.Roam) roamSortOrder ?: sortOrder else sortOrder

    fun withGroupByForActiveView(nextGroupBy: BookshelfGroupBy): BookshelfCategoryViewConfig =
        if (viewMode == BookshelfViewMode.Roam) {
            copy(
                roamGroupBy = nextGroupBy,
                roamSubGroupBy = roamSubGroupBy?.let { sanitizeSubGroupBy(nextGroupBy, it) },
            )
        } else {
            val safeGroupBy = nextGroupBy.orNoneIfRoamOnly()
            copy(
                groupBy = safeGroupBy,
                subGroupBy = sanitizeSubGroupBy(safeGroupBy, subGroupBy),
            )
        }

    fun withSubGroupByForActiveView(nextSubGroupBy: BookshelfGroupBy): BookshelfCategoryViewConfig =
        if (viewMode == BookshelfViewMode.Roam) {
            copy(roamSubGroupBy = sanitizeSubGroupBy(effectiveGroupBy, nextSubGroupBy))
        } else {
            copy(subGroupBy = sanitizeSubGroupBy(groupBy.orNoneIfRoamOnly(), nextSubGroupBy))
        }

    fun withSortByForActiveView(nextSortBy: BookshelfSortBy): BookshelfCategoryViewConfig =
        if (viewMode == BookshelfViewMode.Roam) {
            copy(roamSortBy = nextSortBy)
        } else {
            copy(sortBy = nextSortBy)
        }

    fun withSortOrderForActiveView(nextSortOrder: BookshelfSortOrder): BookshelfCategoryViewConfig =
        if (viewMode == BookshelfViewMode.Roam) {
            copy(roamSortOrder = nextSortOrder)
        } else {
            copy(sortOrder = nextSortOrder)
        }
}

@Serializable
data class BookshelfPinnedGroup(
    val type: BookshelfGroupBy,
    val key: String
)

/**
 * 书架全局配置模型。
 */
@Serializable
data class BookshelfSettings(
    val viewMode: BookshelfViewMode = BookshelfViewMode.Grid,
    val roamCanvasMode: BookshelfRoamCanvasMode = BookshelfRoamCanvasMode.Infinite,
    val listDensity: BookshelfListDensity = BookshelfListDensity.Standard,
    val listStyle: BookshelfListStyle = BookshelfListStyle.Card,
    val groupBy: BookshelfGroupBy = BookshelfGroupBy.None,
    val subGroupBy: BookshelfGroupBy = BookshelfGroupBy.None,
    val subGroupStyle: BookshelfSubGroupStyle = BookshelfSubGroupStyle.Section,
    val gridTitleDisplay: BookshelfGridTitleDisplay = BookshelfGridTitleDisplay.SingleLine,
    val directReading: Boolean = true,
    val resumeReaderOnLaunch: Boolean = true,
    val startupCategoryKey: String? = null,
    val skeuomorphicCover: Boolean = false,
    val gridProgressStyle: BookshelfGridProgressStyle = BookshelfGridProgressStyle.Ring,
    val listProgressStyle: BookshelfListProgressStyle = BookshelfListProgressStyle.LinearBar,
    val showImportOriginBadge: Boolean = false,
    val gridColumns: Int = 0,
    val sortBy: BookshelfSortBy = BookshelfSortBy.DateAdded,
    val sortOrder: BookshelfSortOrder = BookshelfSortOrder.Descending,
    val roamGroupBy: BookshelfGroupBy? = null,
    val roamSubGroupBy: BookshelfGroupBy? = null,
    val roamSortBy: BookshelfSortBy? = null,
    val roamSortOrder: BookshelfSortOrder? = null,
    val showCategoryBar: Boolean = true,
    val showCategoryCount: Boolean = false,
    val rememberCategoryView: Boolean = false,
    val categoryViewConfigs: Map<String, BookshelfCategoryViewConfig> = emptyMap(),
    val groupAliasRules: List<GroupAliasRule> = emptyList(),
    val pinnedBookUuids: Set<String> = emptySet(),
    val pinnedGroups: Set<BookshelfPinnedGroup> = emptySet()
) {
    val effectiveGroupBy: BookshelfGroupBy
        get() = if (viewMode == BookshelfViewMode.Roam) {
            roamGroupBy ?: groupBy.orNoneIfRoamOnly()
        } else {
            groupBy.orNoneIfRoamOnly()
        }

    val effectiveSubGroupBy: BookshelfGroupBy
        get() = if (viewMode == BookshelfViewMode.Roam) {
            sanitizeSubGroupBy(effectiveGroupBy, roamSubGroupBy ?: subGroupBy)
        } else {
            sanitizeSubGroupBy(effectiveGroupBy, subGroupBy)
        }

    val effectiveSortBy: BookshelfSortBy
        get() = if (viewMode == BookshelfViewMode.Roam) roamSortBy ?: sortBy else sortBy

    val effectiveSortOrder: BookshelfSortOrder
        get() = if (viewMode == BookshelfViewMode.Roam) roamSortOrder ?: sortOrder else sortOrder

    fun withGroupByForActiveView(nextGroupBy: BookshelfGroupBy): BookshelfSettings =
        if (viewMode == BookshelfViewMode.Roam) {
            copy(
                roamGroupBy = nextGroupBy,
                roamSubGroupBy = roamSubGroupBy?.let { sanitizeSubGroupBy(nextGroupBy, it) },
            )
        } else {
            val safeGroupBy = nextGroupBy.orNoneIfRoamOnly()
            copy(
                groupBy = safeGroupBy,
                subGroupBy = sanitizeSubGroupBy(safeGroupBy, subGroupBy),
            )
        }

    fun withSubGroupByForActiveView(nextSubGroupBy: BookshelfGroupBy): BookshelfSettings =
        if (viewMode == BookshelfViewMode.Roam) {
            copy(roamSubGroupBy = sanitizeSubGroupBy(effectiveGroupBy, nextSubGroupBy))
        } else {
            copy(subGroupBy = sanitizeSubGroupBy(groupBy.orNoneIfRoamOnly(), nextSubGroupBy))
        }

    fun withSortByForActiveView(nextSortBy: BookshelfSortBy): BookshelfSettings =
        if (viewMode == BookshelfViewMode.Roam) {
            copy(roamSortBy = nextSortBy)
        } else {
            copy(sortBy = nextSortBy)
        }

    fun withSortOrderForActiveView(nextSortOrder: BookshelfSortOrder): BookshelfSettings =
        if (viewMode == BookshelfViewMode.Roam) {
            copy(roamSortOrder = nextSortOrder)
        } else {
            copy(sortOrder = nextSortOrder)
        }

    fun isBookPinned(bookUuid: String): Boolean = bookUuid in pinnedBookUuids

    fun isGroupPinned(type: BookshelfGroupBy, key: String): Boolean =
        type != BookshelfGroupBy.None && !type.isRoamOnly && BookshelfPinnedGroup(type, key) in pinnedGroups

    fun isGroupPinned(group: BookGroup): Boolean = isGroupPinned(group.type, group.key)

    fun currentViewConfig(): BookshelfCategoryViewConfig = BookshelfCategoryViewConfig(
        viewMode = viewMode,
        groupBy = groupBy.orNoneIfRoamOnly(),
        subGroupBy = sanitizeSubGroupBy(groupBy.orNoneIfRoamOnly(), subGroupBy),
        subGroupStyle = subGroupStyle,
        sortBy = sortBy,
        sortOrder = sortOrder,
        roamGroupBy = roamGroupBy,
        roamSubGroupBy = roamSubGroupBy,
        roamSortBy = roamSortBy,
        roamSortOrder = roamSortOrder,
    )

    /**
     * 解析指定分类键当前实际生效的配置：开启按分类记忆且命中该分类记录时应用覆盖，否则沿用全局配置。
     */
    fun resolveForCategoryKey(categoryKey: String?): BookshelfSettings {
        if (!rememberCategoryView || categoryKey.isNullOrBlank()) return this
        val override = categoryViewConfigs[categoryKey] ?: return this
        val safeGroupBy = override.groupBy.orNoneIfRoamOnly()
        return copy(
            viewMode = override.viewMode,
            groupBy = safeGroupBy,
            subGroupBy = sanitizeSubGroupBy(safeGroupBy, override.subGroupBy),
            subGroupStyle = override.subGroupStyle,
            sortBy = override.sortBy,
            sortOrder = override.sortOrder,
            roamGroupBy = override.roamGroupBy,
            roamSubGroupBy = override.roamSubGroupBy,
            roamSortBy = override.roamSortBy,
            roamSortOrder = override.roamSortOrder,
        )
    }

    /**
     * 解析指定分类当前实际生效的配置：开启按分类记忆且命中该分类记录时应用覆盖，否则沿用全局配置。
     */
    fun resolveForCategory(category: BookshelfCategory): BookshelfSettings =
        resolveForCategoryKey(category.key)

    fun hasCustomPreferences(): Boolean =
        viewMode != DEFAULT.viewMode ||
            roamCanvasMode != DEFAULT.roamCanvasMode ||
            listDensity != DEFAULT.listDensity ||
            listStyle != DEFAULT.listStyle ||
            gridTitleDisplay != DEFAULT.gridTitleDisplay ||
            gridColumns != DEFAULT.gridColumns ||
            skeuomorphicCover != DEFAULT.skeuomorphicCover ||
            gridProgressStyle != DEFAULT.gridProgressStyle ||
            listProgressStyle != DEFAULT.listProgressStyle ||
            showImportOriginBadge != DEFAULT.showImportOriginBadge ||
            showCategoryBar != DEFAULT.showCategoryBar ||
            showCategoryCount != DEFAULT.showCategoryCount ||
            rememberCategoryView != DEFAULT.rememberCategoryView ||
            directReading != DEFAULT.directReading ||
            resumeReaderOnLaunch != DEFAULT.resumeReaderOnLaunch ||
            startupCategoryKey != DEFAULT.startupCategoryKey

    fun withDefaultPreferences(): BookshelfSettings = copy(
        viewMode = DEFAULT.viewMode,
        roamCanvasMode = DEFAULT.roamCanvasMode,
        listDensity = DEFAULT.listDensity,
        listStyle = DEFAULT.listStyle,
        gridTitleDisplay = DEFAULT.gridTitleDisplay,
        gridColumns = DEFAULT.gridColumns,
        skeuomorphicCover = DEFAULT.skeuomorphicCover,
        gridProgressStyle = DEFAULT.gridProgressStyle,
        listProgressStyle = DEFAULT.listProgressStyle,
        showImportOriginBadge = DEFAULT.showImportOriginBadge,
        showCategoryBar = DEFAULT.showCategoryBar,
        showCategoryCount = DEFAULT.showCategoryCount,
        rememberCategoryView = DEFAULT.rememberCategoryView,
        directReading = DEFAULT.directReading,
        resumeReaderOnLaunch = DEFAULT.resumeReaderOnLaunch,
        startupCategoryKey = DEFAULT.startupCategoryKey,
    )

    companion object {
        val DEFAULT = BookshelfSettings()
        const val MIN_GRID_COLUMNS = 2
        const val MAX_GRID_COLUMNS = 6
    }
}

/**
 * 书架书籍分组实体。
 *
 * [key] 为归一化后的稳定分组标识（用于列表项 key 与钻取状态锚定）；
 * [name] 始终取自组内书籍的真实原始写法，绝不直接暴露折叠键。
 */
data class BookGroup(
    val type: BookshelfGroupBy,
    val name: String,
    val books: List<Book>,
    val key: String = name,
    val displayAuthors: List<String> = emptyList(),
) {
    val bookCount: Int get() = books.size
}

/**
 * 书架界面渲染展示条目（单本书籍、聚合分组或分区标题）。
 */
sealed interface BookshelfDisplayItem {
    val id: String
    val isPinned: Boolean

    data class SingleBook(
        val book: Book,
        override val isPinned: Boolean = false,
        val sectionKey: String? = null,
    ) : BookshelfDisplayItem {
        override val id: String = if (sectionKey != null) {
            "section_${sectionKey}_book_${book.id}"
        } else {
            "book_${book.id}"
        }
    }

    data class Group(
        val group: BookGroup,
        override val isPinned: Boolean = false
    ) : BookshelfDisplayItem {
        override val id: String = "group_${group.type.name}_${group.key}"
    }

    /** [title] 为 `null` 时表示当前二级维度下的未分组/独立作品区，由 UI 层按维度解析本地化标题。 */
    data class SectionHeader(
        val key: String,
        val subGroupType: BookshelfGroupBy,
        val title: String?,
        val bookCount: Int,
        val group: BookGroup? = null,
        override val isPinned: Boolean = false
    ) : BookshelfDisplayItem {
        override val id: String = "section_$key"
    }
}

/**
 * 根据书架分组与排序设置构建最终展示条目列表。
 *
 * 命中分组规则的书籍（含单书）统一保留为 [BookshelfDisplayItem.Group] 参与组排序与快滚索引；
 * 仅缺失该维度元数据的书籍沉底为 [BookshelfDisplayItem.SingleBook]。
 * [relevanceScores] 非空时，按条目最高相关性得分降序重排（同分保持分组与书架原有顺序）。
 */
fun buildBookshelfDisplayItems(
    books: List<Book>,
    settings: BookshelfSettings,
    preferSimplifiedDisplay: Boolean = isDefaultLocaleSimplifiedChinese(),
    aliasIndex: GroupAliasIndex = GroupAliasIndex.build(settings.groupAliasRules),
    relevanceScores: Map<Long, Int> = emptyMap(),
    readingProgressByBookId: Map<Long, Float> = emptyMap(),
    indexLocale: BookshelfIndexLocale = resolveBookshelfIndexLocale(),
    textBucketResolver: BookshelfTextBucketResolver = bookshelfTextBucketResolver(indexLocale),
    randomSeed: Long = 0L,
): List<BookshelfDisplayItem> {
    val activeGroupBy = settings.effectiveGroupBy
    if (activeGroupBy == BookshelfGroupBy.None || activeGroupBy.isRoamOnly) {
        if (relevanceScores.isNotEmpty() || settings.pinnedBookUuids.isEmpty()) {
            return books.map {
                BookshelfDisplayItem.SingleBook(it, isPinned = settings.isBookPinned(it.bookUuid))
            }
        }
        val (pinnedBooks, normalBooks) = books.partition { settings.isBookPinned(it.bookUuid) }
        return buildList(books.size) {
            pinnedBooks.forEach { add(BookshelfDisplayItem.SingleBook(it, isPinned = true)) }
            normalBooks.forEach { add(BookshelfDisplayItem.SingleBook(it, isPinned = false)) }
        }
    }

    val (rawGroups, ungroupedBooks) = partitionBooksByGroup(
        books = books,
        groupBy = activeGroupBy,
        preferSimplifiedDisplay = preferSimplifiedDisplay,
        aliasIndex = aliasIndex,
        indexLocale = indexLocale,
        textBucketResolver = textBucketResolver,
    )

    val sortedGroups = sortBookGroups(
        groups = rawGroups,
        settings = settings,
        readingProgressByBookId = readingProgressByBookId,
        indexLocale = indexLocale,
        textBucketResolver = textBucketResolver,
        randomSeed = randomSeed,
    )
    if (relevanceScores.isNotEmpty()) {
        return buildRelevanceOrderedDisplayItems(
            sortedGroups = sortedGroups,
            singleBooks = ungroupedBooks,
            settings = settings,
            relevanceScores = relevanceScores,
        )
    }

    val (pinnedGroups, normalGroups) = sortedGroups.partition { settings.isGroupPinned(it) }
    val (pinnedSingles, normalSingles) = ungroupedBooks.partition { settings.isBookPinned(it.bookUuid) }
    return buildList(sortedGroups.size + ungroupedBooks.size) {
        pinnedGroups.forEach { add(BookshelfDisplayItem.Group(it, isPinned = true)) }
        pinnedSingles.forEach { add(BookshelfDisplayItem.SingleBook(it, isPinned = true)) }
        normalGroups.forEach { add(BookshelfDisplayItem.Group(it, isPinned = false)) }
        normalSingles.forEach { add(BookshelfDisplayItem.SingleBook(it, isPinned = false)) }
    }
}

private fun buildRelevanceOrderedDisplayItems(
    sortedGroups: List<BookGroup>,
    singleBooks: List<Book>,
    settings: BookshelfSettings,
    relevanceScores: Map<Long, Int>,
): List<BookshelfDisplayItem> {
    val baseItems: List<BookshelfDisplayItem> =
        sortedGroups.map { BookshelfDisplayItem.Group(it, isPinned = settings.isGroupPinned(it)) } +
            singleBooks.map { BookshelfDisplayItem.SingleBook(it, isPinned = settings.isBookPinned(it.bookUuid)) }
    return baseItems.sortedByDescending { item ->
        when (item) {
            is BookshelfDisplayItem.SingleBook -> relevanceScores[item.book.id] ?: 0
            is BookshelfDisplayItem.Group -> item.group.books.maxOfOrNull { relevanceScores[it.id] ?: 0 } ?: 0
            is BookshelfDisplayItem.SectionHeader -> 0
        }
    }
}

private const val COMPOSITE_AUTHOR_GROUP_KEY_PREFIX = "composite:"
private const val COMPOSITE_AUTHOR_KEY_DELIMITER = "\u001F"

private class AuthorBucket(
    val key: String,
    val canonicalOverride: String?,
) {
    val rawNames = ArrayList<String>(4)
    val bookIndices = ArrayList<Int>(4)
    var anchorBookIndex: Int = -1
    var anchorAuthorCount: Int = Int.MAX_VALUE

    fun recordBook(bookIndex: Int, authorCount: Int, rawName: String) {
        bookIndices.add(bookIndex)
        rawNames.add(rawName)
        if (authorCount < anchorAuthorCount) {
            anchorAuthorCount = authorCount
            anchorBookIndex = bookIndex
        }
    }

    fun resolveDisplayName(preferSimplifiedDisplay: Boolean): String =
        canonicalOverride ?: resolveCanonicalGroupName(rawNames, preferSimplifiedScript = preferSimplifiedDisplay)
}

private fun resolveCompositeAuthorAlias(
    book: Book,
    aliasIndex: GroupAliasIndex,
): Pair<ResolvedGroupIdentity, String>? {
    if (aliasIndex.isEmpty || book.authors.size < 2) return null
    val rawAuthor = book.author?.trim()?.takeIf { it.isNotEmpty() }
    if (rawAuthor != null) {
        val rawIdentity = aliasIndex.resolveGroupIdentity(GroupAliasScope.Author, rawAuthor)
        if (rawIdentity.matchedRule != null) return rawIdentity to rawAuthor
    }
    val joined = BookMetadataSanitizer.joinCreators(book.authors) ?: return null
    if (joined != rawAuthor) {
        val joinedIdentity = aliasIndex.resolveGroupIdentity(GroupAliasScope.Author, joined)
        if (joinedIdentity.matchedRule != null) return joinedIdentity to joined
    }
    return null
}

private fun resolveBookAuthorIdentities(
    book: Book,
    aliasIndex: GroupAliasIndex,
): List<Pair<ResolvedGroupIdentity, String>> {
    resolveCompositeAuthorAlias(book, aliasIndex)?.let { return listOf(it) }
    val seenKeys = HashSet<String>(book.authors.size)
    val resolved = ArrayList<Pair<ResolvedGroupIdentity, String>>(book.authors.size)
    for (authorName in book.authors) {
        val identity = aliasIndex.resolveGroupIdentity(GroupAliasScope.Author, authorName)
        if (identity.key.isNotEmpty() && seenKeys.add(identity.key)) {
            resolved.add(identity to authorName)
        }
    }
    return resolved
}

private fun isSortedStrictSubset(sub: List<Int>, sup: List<Int>): Boolean {
    val subSize = sub.size
    val supSize = sup.size
    if (subSize >= supSize) return false
    if (subSize == 0) return true
    if (sub[0] < sup[0] || sub[subSize - 1] > sup[supSize - 1]) return false
    var i = 0
    var j = 0
    while (i < subSize && j < supSize) {
        val subVal = sub[i]
        val supVal = sup[j]
        when {
            subVal == supVal -> {
                i++
                j++
            }
            subVal > supVal -> {
                j++
                if (supSize - j < subSize - i) return false
            }
            else -> return false
        }
    }
    return i == subSize
}

private fun buildAuthorGroupFromClass(
    members: List<AuthorBucket>,
    indexedBooks: List<Book>,
    preferSimplifiedDisplay: Boolean,
): BookGroup {
    val bookIndices = members.first().bookIndices
    val groupBooks = List(bookIndices.size) { indexedBooks[bookIndices[it]] }
    if (members.size == 1) {
        val only = members.first()
        return BookGroup(
            type = BookshelfGroupBy.Author,
            name = only.resolveDisplayName(preferSimplifiedDisplay),
            books = groupBooks,
            key = only.key,
        )
    }
    val displayAuthors = members.map { it.resolveDisplayName(preferSimplifiedDisplay) }
    val compositeKey = buildString {
        append(COMPOSITE_AUTHOR_GROUP_KEY_PREFIX)
        members.map { it.key }.sorted().joinTo(this, separator = COMPOSITE_AUTHOR_KEY_DELIMITER)
    }
    return BookGroup(
        type = BookshelfGroupBy.Author,
        name = BookMetadataSanitizer.joinCreators(displayAuthors) ?: displayAuthors.joinToString(" / "),
        books = groupBooks,
        key = compositeKey,
        displayAuthors = displayAuthors,
    )
}

private fun resolveMaximalAuthorClass(
    bucket: AuthorBucket,
    resolvedKeysByBook: List<List<String>>,
    bucketsByKey: Map<String, AuthorBucket>,
): List<AuthorBucket>? {
    if (bucket.anchorAuthorCount == 1) return listOf(bucket)
    // 任意满足 S(bucket) ⊆ S(other) 的作者必出现在 bucket 的锚点书上，局部扫描即可精确判定。
    val anchorCoAuthorKeys = resolvedKeysByBook[bucket.anchorBookIndex]
    val members = ArrayList<AuthorBucket>(anchorCoAuthorKeys.size)
    for (otherKey in anchorCoAuthorKeys) {
        if (otherKey == bucket.key) {
            members.add(bucket)
            continue
        }
        val other = bucketsByKey.getValue(otherKey)
        val sizeCmp = other.bookIndices.size.compareTo(bucket.bookIndices.size)
        if (sizeCmp > 0 && isSortedStrictSubset(bucket.bookIndices, other.bookIndices)) {
            return null
        }
        if (sizeCmp == 0 && other.bookIndices == bucket.bookIndices) {
            members.add(other)
        }
    }
    return members
}

private fun partitionBooksByAuthor(
    books: List<Book>,
    preferSimplifiedDisplay: Boolean,
    aliasIndex: GroupAliasIndex,
): Pair<List<BookGroup>, List<Book>> {
    if (books.isEmpty()) return emptyList<BookGroup>() to emptyList()

    val indexedBooks = ArrayList<Book>(books.size)
    val resolvedKeysByBook = ArrayList<List<String>>(books.size)
    val noAuthor = ArrayList<Book>()
    val bucketsByKey = LinkedHashMap<String, AuthorBucket>()

    for (book in books) {
        if (book.authors.isEmpty()) {
            noAuthor.add(book)
            continue
        }
        val entries = resolveBookAuthorIdentities(book, aliasIndex)
        if (entries.isEmpty()) {
            noAuthor.add(book)
            continue
        }
        val bookIndex = indexedBooks.size
        indexedBooks.add(book)
        val keys = ArrayList<String>(entries.size)
        for ((identity, rawName) in entries) {
            keys.add(identity.key)
            val bucket = bucketsByKey.getOrPut(identity.key) {
                AuthorBucket(key = identity.key, canonicalOverride = identity.canonicalNameOverride)
            }
            bucket.recordBook(bookIndex = bookIndex, authorCount = entries.size, rawName = rawName)
        }
        resolvedKeysByBook.add(keys)
    }
    if (indexedBooks.isEmpty()) return emptyList<BookGroup>() to books

    val emittedKeys = HashSet<String>(bucketsByKey.size)
    val groups = ArrayList<BookGroup>(bucketsByKey.size)
    for (bucket in bucketsByKey.values) {
        if (bucket.key in emittedKeys) continue
        val members = resolveMaximalAuthorClass(bucket, resolvedKeysByBook, bucketsByKey) ?: continue
        members.forEach { emittedKeys.add(it.key) }
        groups.add(buildAuthorGroupFromClass(members, indexedBooks, preferSimplifiedDisplay))
    }
    return groups to noAuthor
}

private fun partitionBooksBySubject(
    books: List<Book>,
    preferSimplifiedDisplay: Boolean,
): Pair<List<BookGroup>, List<Book>> {
    if (books.isEmpty()) return emptyList<BookGroup>() to emptyList()
    val rawNamesByKey = LinkedHashMap<String, MutableList<String>>()
    val booksByKey = LinkedHashMap<String, MutableList<Book>>()
    val ungrouped = ArrayList<Book>()

    for (book in books) {
        val seenBookKeys = HashSet<String>(book.subjectList.size)
        for (rawTag in book.subjectList) {
            val trimmed = rawTag.trim()
            if (trimmed.isEmpty()) continue
            val key = normalizeSearchField(trimmed, mergeCjkVariants = true)
            if (key.isEmpty() || !seenBookKeys.add(key)) continue
            rawNamesByKey.getOrPut(key) { ArrayList() }.add(trimmed)
            booksByKey.getOrPut(key) { ArrayList() }.add(book)
        }
        if (seenBookKeys.isEmpty()) {
            ungrouped.add(book)
        }
    }

    val groups = booksByKey.entries.map { (key, groupBooks) ->
        val displayName = resolveCanonicalGroupName(
            rawValues = rawNamesByKey[key].orEmpty(),
            preferSimplifiedScript = preferSimplifiedDisplay,
        )
        BookGroup(
            type = BookshelfGroupBy.Subject,
            name = displayName,
            books = groupBooks,
            key = key,
        )
    }
    return groups to ungrouped
}

private fun partitionBooksByGroup(
    books: List<Book>,
    groupBy: BookshelfGroupBy,
    preferSimplifiedDisplay: Boolean,
    aliasIndex: GroupAliasIndex,
    indexLocale: BookshelfIndexLocale,
    textBucketResolver: BookshelfTextBucketResolver,
): Pair<List<BookGroup>, List<Book>> = when (groupBy) {
    BookshelfGroupBy.None,
    BookshelfGroupBy.CoverHue -> emptyList<BookGroup>() to books
    BookshelfGroupBy.Author -> partitionBooksByAuthor(
        books = books,
        preferSimplifiedDisplay = preferSimplifiedDisplay,
        aliasIndex = aliasIndex,
    )
    BookshelfGroupBy.Series -> {
        val (withSeries, noSeries) = books.partition { !it.series.isNullOrBlank() }
        val canonicalOverrides = HashMap<String, String>()
        val groups = withSeries.groupBy { book ->
            val identity = aliasIndex.resolveGroupIdentity(GroupAliasScope.Series, book.series!!)
            identity.canonicalNameOverride?.let { canonicalOverrides.putIfAbsent(identity.key, it) }
            identity.key
        }.map { (groupKey, groupBooks) ->
            val sortedSeriesBooks = sortSeriesBooks(groupBooks, indexLocale, textBucketResolver)
            val displayName = canonicalOverrides[groupKey] ?: resolveCanonicalGroupName(
                rawValues = sortedSeriesBooks.mapNotNull { it.series },
                preferSimplifiedScript = preferSimplifiedDisplay
            )
            BookGroup(
                type = BookshelfGroupBy.Series,
                name = displayName,
                books = sortedSeriesBooks,
                key = groupKey
            )
        }
        groups to noSeries
    }
    BookshelfGroupBy.Subject -> partitionBooksBySubject(
        books = books,
        preferSimplifiedDisplay = preferSimplifiedDisplay,
    )
    BookshelfGroupBy.Directory -> {
        val (withDir, noDir) = books.partition { !it.extractOriginalDirectoryName().isNullOrBlank() }
        val groups = withDir.groupBy { it.extractOriginalDirectoryName()!!.trim() }.map { (dir, groupBooks) ->
            BookGroup(
                type = BookshelfGroupBy.Directory,
                name = dir,
                books = groupBooks,
                key = dir
            )
        }
        groups to noDir
    }
    BookshelfGroupBy.Origin -> {
        val groups = books
            .groupBy { it.resolveImportOrigin() }
            .entries
            .sortedBy { it.key.ordinal }
            .map { (origin, groupBooks) ->
                BookGroup(
                    type = BookshelfGroupBy.Origin,
                    name = origin.name,
                    books = groupBooks,
                    key = origin.name
                )
            }
        groups to emptyList()
    }
}

/**
 * 解析书籍详情页封面轮播集合：
 * - 若 [anchorBook] 带有 `series` 元数据，严格按同系列多卷规则解析（单卷不回退分组）；
 * - 若 [anchorBook] 无系列，则按书架当前 `groupBy` / `effectiveSubGroupBy` 回退至 `Author` / `Directory`
 *   对应分组或二级散书区，并保持与书架一致的排序口径；
 * - 最终落入 `Author` 维度时仅聚合无系列的散书，落入 `Directory` 维度时保留同目录全部书籍。
 */
fun resolveBookDetailCarouselBooks(
    anchorBook: Book,
    allBooks: List<Book>,
    settings: BookshelfSettings,
    activeBookId: Long = anchorBook.id,
    categoryBookIds: Set<Long>? = null,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.build(settings.groupAliasRules),
    preferSimplifiedDisplay: Boolean = isDefaultLocaleSimplifiedChinese(),
    indexLocale: BookshelfIndexLocale = resolveBookshelfIndexLocale(),
    textBucketResolver: BookshelfTextBucketResolver = bookshelfTextBucketResolver(indexLocale),
): List<Book> {
    if (!anchorBook.series.isNullOrBlank()) {
        return resolveSeriesBooks(
            currentBook = anchorBook,
            allBooks = allBooks,
            aliasIndex = aliasIndex,
            indexLocale = indexLocale,
            textBucketResolver = textBucketResolver,
        )
    }

    val primary = settings.effectiveGroupBy
    val sub = settings.effectiveSubGroupBy
    if (primary == BookshelfGroupBy.None || primary.isRoamOnly) return listOf(anchorBook)
    if (!primary.isCarouselFallbackEligible() && !sub.isCarouselFallbackEligible()) {
        return listOf(anchorBook)
    }

    val rawCandidates = filterCarouselCandidates(
        anchorBook = anchorBook,
        allBooks = allBooks,
        activeBookId = activeBookId,
        categoryBookIds = categoryBookIds,
    )
    if (rawCandidates.size < 2) return listOf(anchorBook)

    val sortedCandidates = sortBookshelfBooks(
        books = rawCandidates,
        sortBy = settings.effectiveSortBy,
        sortOrder = settings.effectiveSortOrder,
        indexLocale = indexLocale,
        textBucketResolver = textBucketResolver,
    )
    val (primaryGroups, _) = partitionBooksByGroup(
        books = sortedCandidates,
        groupBy = primary,
        preferSimplifiedDisplay = preferSimplifiedDisplay,
        aliasIndex = aliasIndex,
        indexLocale = indexLocale,
        textBucketResolver = textBucketResolver,
    )
    val parentGroup = primaryGroups.firstOrNull { group ->
        group.books.any { it.id == anchorBook.id }
    } ?: return listOf(anchorBook)

    if (sub == BookshelfGroupBy.None || sub == BookshelfGroupBy.Origin || sub.isRoamOnly) {
        return finalizeCarouselFallback(
            anchorBook = anchorBook,
            fallbackDimension = primary,
            books = parentGroup.books,
        )
    }

    return resolveSubGroupCarouselFallback(
        anchorBook = anchorBook,
        parentGroup = parentGroup,
        primary = primary,
        sub = sub,
        preferSimplifiedDisplay = preferSimplifiedDisplay,
        aliasIndex = aliasIndex,
        indexLocale = indexLocale,
        textBucketResolver = textBucketResolver,
    )
}

private fun filterCarouselCandidates(
    anchorBook: Book,
    allBooks: List<Book>,
    activeBookId: Long,
    categoryBookIds: Set<Long>?,
): List<Book> {
    val filtered = allBooks.filter { candidate ->
        val isProtected = candidate.id == anchorBook.id || candidate.id == activeBookId
        val keepByShelf = isProtected || candidate.isOnShelf
        val keepByCategory = categoryBookIds == null || candidate.id in categoryBookIds || candidate.id == anchorBook.id
        keepByShelf && keepByCategory
    }
    return if (filtered.any { it.id == anchorBook.id }) filtered else filtered + anchorBook
}

private fun resolveSubGroupCarouselFallback(
    anchorBook: Book,
    parentGroup: BookGroup,
    primary: BookshelfGroupBy,
    sub: BookshelfGroupBy,
    preferSimplifiedDisplay: Boolean,
    aliasIndex: GroupAliasIndex,
    indexLocale: BookshelfIndexLocale,
    textBucketResolver: BookshelfTextBucketResolver,
): List<Book> {
    val (rawSubGroups, ungroupedInParent) = partitionBooksByGroup(
        books = parentGroup.books,
        groupBy = sub,
        preferSimplifiedDisplay = preferSimplifiedDisplay,
        aliasIndex = aliasIndex,
        indexLocale = indexLocale,
        textBucketResolver = textBucketResolver,
    )
    val matchedSubGroup = rawSubGroups.firstOrNull { group ->
        group.books.any { it.id == anchorBook.id }
    }
    if (matchedSubGroup != null) {
        return finalizeCarouselFallback(
            anchorBook = anchorBook,
            fallbackDimension = sub,
            books = matchedSubGroup.books,
        )
    }
    return finalizeCarouselFallback(
        anchorBook = anchorBook,
        fallbackDimension = primary,
        books = ungroupedInParent,
    )
}

private fun finalizeCarouselFallback(
    anchorBook: Book,
    fallbackDimension: BookshelfGroupBy,
    books: List<Book>,
): List<Book> {
    if (!fallbackDimension.isCarouselFallbackEligible()) return listOf(anchorBook)
    val effective = when (fallbackDimension) {
        BookshelfGroupBy.Author -> books.filter { it.id == anchorBook.id || it.series.isNullOrBlank() }
        else -> books
    }
    return if (effective.size >= 2) effective else listOf(anchorBook)
}

/**
 * 解析与 [currentBook] 同属一个系列的有序卷次列表，复用书架的系列别名归一与卷号排序口径。
 * 默认过滤已移出书架的同系列书籍（当前打开的书籍本身除外）。
 */
fun resolveSeriesBooks(
    currentBook: Book,
    allBooks: List<Book>,
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    indexLocale: BookshelfIndexLocale = resolveBookshelfIndexLocale(),
    textBucketResolver: BookshelfTextBucketResolver = bookshelfTextBucketResolver(indexLocale),
): List<Book> {
    val rawSeries = currentBook.series?.trim()?.takeIf { it.isNotEmpty() } ?: return listOf(currentBook)
    val targetKey = aliasIndex.resolveGroupIdentity(GroupAliasScope.Series, rawSeries).key
    val matched = allBooks.filter { candidate ->
        if (candidate.id == currentBook.id) return@filter true
        if (candidate.isArchived) return@filter false
        val series = candidate.series?.trim()?.takeIf { it.isNotEmpty() } ?: return@filter false
        aliasIndex.resolveGroupIdentity(GroupAliasScope.Series, series).key == targetKey
    }.let { list ->
        if (list.any { it.id == currentBook.id }) list else list + currentBook
    }
    if (matched.size <= 1) return matched
    return sortSeriesBooks(matched, indexLocale, textBucketResolver, tieBreakById = true)
}

/**
 * 构建分组钻取后的单书展示列表：系列分组保持卷号顺序，其余维度响应书籍置顶并维持组内排序。
 */
fun buildGroupBookDisplayItems(
    group: BookGroup,
    settings: BookshelfSettings,
    sectionKey: String? = null,
): List<BookshelfDisplayItem.SingleBook> {
    if (group.type == BookshelfGroupBy.Series || settings.pinnedBookUuids.isEmpty()) {
        return group.books.map { BookshelfDisplayItem.SingleBook(it, sectionKey = sectionKey) }
    }
    val (pinnedBooks, normalBooks) = group.books.partition { settings.isBookPinned(it.bookUuid) }
    return buildList(group.books.size) {
        pinnedBooks.forEach { add(BookshelfDisplayItem.SingleBook(it, isPinned = true, sectionKey = sectionKey)) }
        normalBooks.forEach { add(BookshelfDisplayItem.SingleBook(it, isPinned = false, sectionKey = sectionKey)) }
    }
}

/**
 * 在一级分组内按 [BookshelfSettings.effectiveSubGroupBy] 与 [BookshelfSettings.subGroupStyle] 构建二级展示条目。
 *
 * 命中二级规则的分组（含单书）均保留独立分组/独立小节；分区模式下若全部书籍均缺失该二级元数据则退化为平铺。
 */
fun buildSubGroupDisplayItems(
    parentGroup: BookGroup,
    settings: BookshelfSettings,
    preferSimplifiedDisplay: Boolean = isDefaultLocaleSimplifiedChinese(),
    aliasIndex: GroupAliasIndex = GroupAliasIndex.build(settings.groupAliasRules),
    readingProgressByBookId: Map<Long, Float> = emptyMap(),
    indexLocale: BookshelfIndexLocale = resolveBookshelfIndexLocale(),
    textBucketResolver: BookshelfTextBucketResolver = bookshelfTextBucketResolver(indexLocale),
    randomSeed: Long = 0L,
): List<BookshelfDisplayItem> {
    val effectiveSubGroupBy = sanitizeSubGroupBy(parentGroup.type, settings.effectiveSubGroupBy)
    if (effectiveSubGroupBy == BookshelfGroupBy.None) {
        return buildGroupBookDisplayItems(parentGroup, settings)
    }

    val nestedSettings = settings.copy(
        groupBy = effectiveSubGroupBy,
        subGroupBy = BookshelfGroupBy.None,
        roamGroupBy = null,
        roamSubGroupBy = null,
        pinnedBookUuids = if (parentGroup.type == BookshelfGroupBy.Series) emptySet() else settings.pinnedBookUuids
    )
    val nestedItems = buildBookshelfDisplayItems(
        books = parentGroup.books,
        settings = nestedSettings,
        preferSimplifiedDisplay = preferSimplifiedDisplay,
        aliasIndex = aliasIndex,
        readingProgressByBookId = readingProgressByBookId,
        indexLocale = indexLocale,
        textBucketResolver = textBucketResolver,
        randomSeed = randomSeed,
    )

    if (settings.subGroupStyle == BookshelfSubGroupStyle.Folder) {
        return nestedItems
    }

    val subGroupItems = nestedItems.filterIsInstance<BookshelfDisplayItem.Group>()
    if (subGroupItems.isEmpty()) {
        return buildGroupBookDisplayItems(parentGroup, settings)
    }
    val looseBookItems = nestedItems.filterIsInstance<BookshelfDisplayItem.SingleBook>()

    return buildList(subGroupItems.size + parentGroup.books.size + 1) {
        for (subGroupItem in subGroupItems) {
            val subGroup = subGroupItem.group
            val subSectionKey = "${subGroup.type.name}_${subGroup.key}"
            add(
                BookshelfDisplayItem.SectionHeader(
                    key = subSectionKey,
                    subGroupType = effectiveSubGroupBy,
                    title = subGroup.name,
                    bookCount = subGroup.bookCount,
                    group = subGroup,
                    isPinned = subGroupItem.isPinned
                )
            )
            addAll(buildGroupBookDisplayItems(subGroup, settings, sectionKey = subSectionKey))
        }
        if (looseBookItems.isNotEmpty()) {
            val ungroupedKey = "${effectiveSubGroupBy.name}_ungrouped"
            add(
                BookshelfDisplayItem.SectionHeader(
                    key = ungroupedKey,
                    subGroupType = effectiveSubGroupBy,
                    title = null,
                    bookCount = looseBookItems.size,
                    group = null
                )
            )
            looseBookItems.forEach { item ->
                add(item.copy(sectionKey = ungroupedKey))
            }
        }
    }
}

private const val LEADING_SORT_DECORATIONS = "《》〈〉「」『』【】〔〕（）()[]\"'“”‘’·•"
private const val PINYIN_BUCKET_ORDER_KANA_BASE = 26
private const val PINYIN_BUCKET_ORDER_KANA_END = 35
private const val PINYIN_BUCKET_ORDER_SYMBOL = 36
private const val JP_BUCKET_ORDER_HAN = 10
private const val JP_BUCKET_ORDER_LATIN_BASE = 11
private const val JP_BUCKET_ORDER_SYMBOL = 37
private const val JP_HAN_LABEL = "漢"
private const val SYMBOL_BUCKET_LABEL = "#"
private const val KATAKANA_TO_HIRAGANA_DELTA = 0x60
private val PUBLISH_YEAR_MONTH_DAY_REGEX = Regex("""(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})""")
private val PUBLISH_YEAR_MONTH_REGEX = Regex("""(\d{4})[-/.](\d{1,2})""")
private val PUBLISH_YEAR_REGEX = Regex("""(\d{4})""")

private val BookshelfPinyinCollator: ThreadLocal<Collator> = ThreadLocal.withInitial {
    Collator.getInstance(Locale.SIMPLIFIED_CHINESE).apply {
        strength = Collator.PRIMARY
    }
}

private val BookshelfJapaneseCollator: ThreadLocal<Collator> = ThreadLocal.withInitial {
    Collator.getInstance(Locale.JAPANESE).apply {
        strength = Collator.PRIMARY
    }
}

/**
 * 书架文本排序与索引分桶体系：中/英文界面走 `A–Z → かな → #`，日文界面走 `あ..わ → 漢 → A–Z → #`。
 */
enum class BookshelfIndexLocale {
    Pinyin,
    Japanese,
}

fun resolveBookshelfIndexLocale(locale: Locale = Locale.getDefault()): BookshelfIndexLocale =
    if (locale.language.equals("ja", ignoreCase = true)) {
        BookshelfIndexLocale.Japanese
    } else {
        BookshelfIndexLocale.Pinyin
    }

data class BookshelfIndexBucket(
    val order: Int,
    val label: String,
)

fun interface BookshelfTextBucketResolver {
    fun resolveBucket(raw: String): BookshelfIndexBucket
}

data class PublishDateSortKey(
    val year: Int,
    val month: Int? = null,
    val day: Int? = null,
) : Comparable<PublishDateSortKey> {
    val sortValue: Int
        get() = year * 10_000 + (month ?: 0) * 100 + (day ?: 0)

    fun formatBucketLabel(): String = if (month != null) {
        "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}"
    } else {
        year.toString().padStart(4, '0')
    }

    override fun compareTo(other: PublishDateSortKey): Int = sortValue.compareTo(other.sortValue)
}

fun parsePublishDateSortKey(raw: String?): PublishDateSortKey? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    PUBLISH_YEAR_MONTH_DAY_REGEX.find(trimmed)?.let { match ->
        val year = match.groupValues[1].toIntOrNull()
        val month = match.groupValues[2].toIntOrNull()
        val day = match.groupValues[3].toIntOrNull()
        if (year != null && month in 1..12 && day in 1..31) {
            return PublishDateSortKey(year = year, month = month, day = day)
        }
    }
    PUBLISH_YEAR_MONTH_REGEX.find(trimmed)?.let { match ->
        val year = match.groupValues[1].toIntOrNull()
        val month = match.groupValues[2].toIntOrNull()
        if (year != null && month in 1..12) {
            return PublishDateSortKey(year = year, month = month)
        }
    }
    PUBLISH_YEAR_REGEX.find(trimmed)?.let { match ->
        val year = match.groupValues[1].toIntOrNull()
        if (year != null) {
            return PublishDateSortKey(year = year)
        }
    }
    return null
}

fun comparePublishDateKeys(
    a: PublishDateSortKey?,
    b: PublishDateSortKey?,
    descending: Boolean,
): Int {
    if (a == null && b == null) return 0
    if (a == null) return 1
    if (b == null) return -1
    return if (descending) b.compareTo(a) else a.compareTo(b)
}

/**
 * 剥离书名/作者开头常见装饰标点与空白（如 `《三体》` -> `三体》`），确保排序与索引归桶一致。
 */
fun stripLeadingSortDecoration(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    var start = 0
    while (start < trimmed.length) {
        val ch = trimmed[start]
        if (ch.isWhitespace() || ch in LEADING_SORT_DECORATIONS) {
            start++
        } else {
            break
        }
    }
    return if (start < trimmed.length) trimmed.substring(start) else trimmed
}

/**
 * 将文本首字归入中/英文书架索引桶：`A`..`Z`（英文与汉字拼音同桶）→ `あ`..`わ`（日文五十音行）→ `#`（数字与符号）。
 */
fun resolvePinyinIndexBucket(
    raw: String,
    latinInitialResolver: (Char) -> Char? = ::resolveDefaultLatinInitial,
): BookshelfIndexBucket {
    val cleaned = stripLeadingSortDecoration(raw)
    if (cleaned.isEmpty()) return BookshelfIndexBucket(PINYIN_BUCKET_ORDER_SYMBOL, SYMBOL_BUCKET_LABEL)
    val normalized = Normalizer.normalize(cleaned, Normalizer.Form.NFKC)
    val first = normalized.firstOrNull() ?: return BookshelfIndexBucket(PINYIN_BUCKET_ORDER_SYMBOL, SYMBOL_BUCKET_LABEL)
    if (first in 'a'..'z' || first in 'A'..'Z') {
        val upper = first.uppercaseChar()
        return BookshelfIndexBucket(upper - 'A', upper.toString())
    }
    if (first.isDigit()) return BookshelfIndexBucket(PINYIN_BUCKET_ORDER_SYMBOL, SYMBOL_BUCKET_LABEL)
    resolveJapaneseKanaRow(first)?.let { kanaRow ->
        return BookshelfIndexBucket(PINYIN_BUCKET_ORDER_KANA_BASE + kanaRow.order, kanaRow.label)
    }
    val resolved = latinInitialResolver(first)?.uppercaseChar()
    if (resolved != null && resolved in 'A'..'Z') {
        return BookshelfIndexBucket(resolved - 'A', resolved.toString())
    }
    return BookshelfIndexBucket(PINYIN_BUCKET_ORDER_SYMBOL, SYMBOL_BUCKET_LABEL)
}

private fun resolveDefaultLatinInitial(ch: Char): Char? {
    val decomposed = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
    return decomposed.firstOrNull { it in 'a'..'z' || it in 'A'..'Z' }?.uppercaseChar()
}

/**
 * 将文本首字归入日文五十音行（`あ`..`わ`）、无注音汉字（`漢`）、拉丁字母（`A`..`Z`）或 `#`。
 */
fun resolveJapaneseIndexBucket(raw: String): BookshelfIndexBucket {
    val cleaned = stripLeadingSortDecoration(raw)
    if (cleaned.isEmpty()) return BookshelfIndexBucket(JP_BUCKET_ORDER_SYMBOL, SYMBOL_BUCKET_LABEL)
    val normalized = Normalizer.normalize(cleaned, Normalizer.Form.NFKC)
    val first = normalized.firstOrNull() ?: return BookshelfIndexBucket(JP_BUCKET_ORDER_SYMBOL, SYMBOL_BUCKET_LABEL)
    resolveJapaneseKanaRow(first)?.let { return it }
    if (isHanIdeograph(first)) return BookshelfIndexBucket(JP_BUCKET_ORDER_HAN, JP_HAN_LABEL)
    if (first in 'a'..'z' || first in 'A'..'Z') {
        val upper = first.uppercaseChar()
        return BookshelfIndexBucket(JP_BUCKET_ORDER_LATIN_BASE + (upper - 'A'), upper.toString())
    }
    return BookshelfIndexBucket(JP_BUCKET_ORDER_SYMBOL, SYMBOL_BUCKET_LABEL)
}

private fun resolveJapaneseKanaRow(ch: Char): BookshelfIndexBucket? {
    val hira = when {
        ch == '\u30F4' -> '\u3046' // ヴ -> う (あ行)
        ch in '\u30A1'..'\u30F6' -> (ch.code - KATAKANA_TO_HIRAGANA_DELTA).toChar()
        else -> ch
    }
    return when (hira) {
        in '\u3041'..'\u304A', '\u3094' -> BookshelfIndexBucket(0, "あ")
        in '\u304B'..'\u3054', '\u3095', '\u3096' -> BookshelfIndexBucket(1, "か")
        in '\u3055'..'\u305E' -> BookshelfIndexBucket(2, "さ")
        in '\u305F'..'\u3069' -> BookshelfIndexBucket(3, "た")
        in '\u306A'..'\u306E' -> BookshelfIndexBucket(4, "な")
        in '\u306F'..'\u307D' -> BookshelfIndexBucket(5, "は")
        in '\u307E'..'\u3082' -> BookshelfIndexBucket(6, "ま")
        in '\u3083'..'\u3088' -> BookshelfIndexBucket(7, "や")
        in '\u3089'..'\u308D' -> BookshelfIndexBucket(8, "ら")
        in '\u308E'..'\u3093' -> BookshelfIndexBucket(9, "わ")
        else -> null
    }
}

private fun isHanIdeograph(ch: Char): Boolean =
    ch in '\u4E00'..'\u9FFF' || ch in '\u3400'..'\u4DBF' || ch in '\uF900'..'\uFAFF'

fun bookshelfTextBucketResolver(
    indexLocale: BookshelfIndexLocale,
    latinInitialResolver: (Char) -> Char? = ::resolveDefaultLatinInitial,
): BookshelfTextBucketResolver = when (indexLocale) {
    BookshelfIndexLocale.Pinyin -> BookshelfTextBucketResolver { raw ->
        resolvePinyinIndexBucket(raw, latinInitialResolver)
    }
    BookshelfIndexLocale.Japanese -> BookshelfTextBucketResolver(::resolveJapaneseIndexBucket)
}

/**
 * Bucket-First 书架文本比较器：第一关键字严格按 [bucketResolver] 桶序排列，确保与快滚索引单调一致；
 * 同桶内按目标语言 Collator 与自然数值序稳定比较。
 */
fun bookshelfTextComparator(
    indexLocale: BookshelfIndexLocale,
    bucketResolver: BookshelfTextBucketResolver = bookshelfTextBucketResolver(indexLocale),
): Comparator<String> = Comparator { a, b ->
    val bucketA = bucketResolver.resolveBucket(a)
    val bucketB = bucketResolver.resolveBucket(b)
    if (bucketA.order != bucketB.order) {
        return@Comparator bucketA.order.compareTo(bucketB.order)
    }
    val keyA = Normalizer.normalize(stripLeadingSortDecoration(a), Normalizer.Form.NFKC)
    val keyB = Normalizer.normalize(stripLeadingSortDecoration(b), Normalizer.Form.NFKC)
    val collator = when {
        indexLocale == BookshelfIndexLocale.Japanese ||
            bucketA.order in PINYIN_BUCKET_ORDER_KANA_BASE..PINYIN_BUCKET_ORDER_KANA_END ->
            BookshelfJapaneseCollator.get()
        else -> BookshelfPinyinCollator.get()
    }
    compareNaturalBookshelfText(keyA, keyB, collator)
}

/**
 * 带空值沉底语义的文本比较：空白字符串在升序与降序下均固定排在末尾。
 */
fun compareBookshelfSortText(
    a: String,
    b: String,
    textComparator: Comparator<String>,
    descending: Boolean,
    blankLast: Boolean,
): Int {
    if (blankLast) {
        val blankA = a.isBlank()
        val blankB = b.isBlank()
        if (blankA && blankB) return 0
        if (blankA) return 1
        if (blankB) return -1
    }
    val cmp = textComparator.compare(a, b)
    return if (descending) -cmp else cmp
}

/**
 * 解析单本书在指定排序维度与索引语言下的排序/分桶键（日文模式下优先使用 EPUB/MOBI `file-as` 假名注音）。
 */
fun resolveBookSortText(
    book: Book,
    sortBy: BookshelfSortBy,
    indexLocale: BookshelfIndexLocale,
): String = when (sortBy) {
    BookshelfSortBy.Title -> if (indexLocale == BookshelfIndexLocale.Japanese) {
        book.titleSort?.takeIf { it.isNotBlank() } ?: book.title
    } else {
        book.title
    }
    BookshelfSortBy.FileName -> stripFileNameExtension(book.originalFileName)
    BookshelfSortBy.Author -> if (indexLocale == BookshelfIndexLocale.Japanese) {
        book.authorSort?.takeIf { it.isNotBlank() } ?: book.authors.firstOrNull() ?: book.author.orEmpty()
    } else {
        book.authors.firstOrNull() ?: book.author.orEmpty()
    }
    BookshelfSortBy.Series -> book.series.orEmpty()
    BookshelfSortBy.DateAdded,
    BookshelfSortBy.PublishDate,
    BookshelfSortBy.LastRead,
    BookshelfSortBy.ReadingProgress,
    BookshelfSortBy.WordCount,
    BookshelfSortBy.FileSize -> book.title
}

/**
 * 解析书籍分组在指定排序维度与索引语言下的排序/分桶键。
 */
fun resolveGroupSortText(
    group: BookGroup,
    sortBy: BookshelfSortBy,
    indexLocale: BookshelfIndexLocale,
): String = when (sortBy) {
    BookshelfSortBy.Author -> {
        if (indexLocale == BookshelfIndexLocale.Japanese) {
            group.books.firstNotNullOfOrNull { it.authorSort?.takeIf(String::isNotBlank) }
                ?: if (group.type == BookshelfGroupBy.Author) group.name else group.books.firstOrNull()?.author.orEmpty()
        } else if (group.type == BookshelfGroupBy.Author) {
            group.name
        } else {
            group.books.firstOrNull()?.author.orEmpty()
        }
    }
    BookshelfSortBy.Title,
    BookshelfSortBy.FileName,
    BookshelfSortBy.Series,
    BookshelfSortBy.DateAdded,
    BookshelfSortBy.PublishDate,
    BookshelfSortBy.LastRead,
    BookshelfSortBy.ReadingProgress,
    BookshelfSortBy.WordCount,
    BookshelfSortBy.FileSize -> group.name
}

private const val RANDOM_SORT_MIX_SALT_BOOK: Long = 0x9E3779B97F4A7C15UL.toLong()
private const val RANDOM_SORT_MIX_SALT_GROUP: Long = 0x517CC1B727220A95L

internal fun randomBookSortHash(bookId: Long, randomSeed: Long): Long =
    mixBookshelfSortHash(bookId xor (randomSeed * RANDOM_SORT_MIX_SALT_BOOK))

internal fun randomGroupSortHash(groupType: BookshelfGroupBy, groupKey: String, randomSeed: Long): Long {
    val keyHash = groupKey.hashCode().toLong() xor ((groupType.ordinal.toLong() + 1L) shl 32)
    return mixBookshelfSortHash(keyHash xor (randomSeed * RANDOM_SORT_MIX_SALT_GROUP))
}

private fun mixBookshelfSortHash(zInput: Long): Long {
    var z = zInput
    z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
    z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
    return z xor (z ushr 31)
}

/**
 * 书架单书排序比较器：与书架视图排序规则保持一致，主序相同时按书名与 ID 稳定破平。
 */
fun bookshelfBookComparator(
    sortBy: BookshelfSortBy,
    sortOrder: BookshelfSortOrder,
    indexLocale: BookshelfIndexLocale = resolveBookshelfIndexLocale(),
    textBucketResolver: BookshelfTextBucketResolver = bookshelfTextBucketResolver(indexLocale),
    readingProgressByBookId: Map<Long, Float> = emptyMap(),
    randomSeed: Long = 0L,
): Comparator<Book> {
    if (sortOrder == BookshelfSortOrder.Random) {
        return Comparator { a, b ->
            val hashCmp = randomBookSortHash(a.id, randomSeed).compareTo(randomBookSortHash(b.id, randomSeed))
            if (hashCmp != 0) hashCmp else a.id.compareTo(b.id)
        }
    }
    val textComparator = bookshelfTextComparator(indexLocale, textBucketResolver)
    val descending = sortOrder == BookshelfSortOrder.Descending
    return Comparator { a, b ->
        val primary = when (sortBy) {
            BookshelfSortBy.Title -> compareBookshelfSortText(
                a = resolveBookSortText(a, BookshelfSortBy.Title, indexLocale),
                b = resolveBookSortText(b, BookshelfSortBy.Title, indexLocale),
                textComparator = textComparator,
                descending = descending,
                blankLast = false,
            )
            BookshelfSortBy.FileName -> compareBookshelfSortText(
                a = resolveBookSortText(a, BookshelfSortBy.FileName, indexLocale),
                b = resolveBookSortText(b, BookshelfSortBy.FileName, indexLocale),
                textComparator = textComparator,
                descending = descending,
                blankLast = true,
            )
            BookshelfSortBy.Author -> compareBookshelfSortText(
                a = resolveBookSortText(a, BookshelfSortBy.Author, indexLocale),
                b = resolveBookSortText(b, BookshelfSortBy.Author, indexLocale),
                textComparator = textComparator,
                descending = descending,
                blankLast = true,
            )
            BookshelfSortBy.Series -> {
                val seriesCmp = compareBookshelfSortText(
                    a = resolveBookSortText(a, BookshelfSortBy.Series, indexLocale),
                    b = resolveBookSortText(b, BookshelfSortBy.Series, indexLocale),
                    textComparator = textComparator,
                    descending = descending,
                    blankLast = true,
                )
                if (seriesCmp != 0) {
                    seriesCmp
                } else if (!a.series.isNullOrBlank() && !b.series.isNullOrBlank()) {
                    compareSeriesPositions(a.seriesPosition, b.seriesPosition, descending = descending)
                } else {
                    0
                }
            }
            BookshelfSortBy.DateAdded -> compareEpochMillis(a.createdAt, b.createdAt, descending = descending)
            BookshelfSortBy.PublishDate -> comparePublishDateKeys(
                a = parsePublishDateSortKey(a.publishDate),
                b = parsePublishDateSortKey(b.publishDate),
                descending = descending,
            )
            BookshelfSortBy.LastRead -> compareEpochMillis(a.lastReadAt, b.lastReadAt, descending = descending)
            BookshelfSortBy.ReadingProgress -> compareReadingProgress(
                a = readingProgressByBookId[a.id],
                b = readingProgressByBookId[b.id],
                descending = descending,
            )
            BookshelfSortBy.WordCount -> comparePositiveMetric(a.wordCount, b.wordCount, descending = descending)
            BookshelfSortBy.FileSize -> comparePositiveMetric(a.fileSize, b.fileSize, descending = descending)
        }
        if (primary != 0) {
            primary
        } else {
            val titleCmp = textComparator.compare(
                resolveBookSortText(a, BookshelfSortBy.Title, indexLocale),
                resolveBookSortText(b, BookshelfSortBy.Title, indexLocale),
            )
            if (titleCmp != 0) titleCmp else a.id.compareTo(b.id)
        }
    }
}

private fun compareSeriesPositions(a: Float?, b: Float?, descending: Boolean): Int {
    val validA = a?.takeIf { it.isFinite() }
    val validB = b?.takeIf { it.isFinite() }
    if (validA == null && validB == null) return 0
    if (validA == null) return 1
    if (validB == null) return -1
    return if (descending) validB.compareTo(validA) else validA.compareTo(validB)
}

class PrecomputedTextSortKey(
    val isBlank: Boolean,
    val bucketOrder: Int,
    val normalizedKey: String,
)

fun precomputeTextSortKey(
    raw: String,
    bucketResolver: BookshelfTextBucketResolver,
): PrecomputedTextSortKey {
    if (raw.isBlank()) {
        return PrecomputedTextSortKey(
            isBlank = true,
            bucketOrder = bucketResolver.resolveBucket("").order,
            normalizedKey = "",
        )
    }
    val stripped = stripLeadingSortDecoration(raw)
    val normalized = Normalizer.normalize(stripped, Normalizer.Form.NFKC)
    val bucket = bucketResolver.resolveBucket(raw)
    return PrecomputedTextSortKey(
        isBlank = false,
        bucketOrder = bucket.order,
        normalizedKey = normalized,
    )
}

fun comparePrecomputedTextKeys(
    a: PrecomputedTextSortKey,
    b: PrecomputedTextSortKey,
    indexLocale: BookshelfIndexLocale,
    descending: Boolean = false,
    blankLast: Boolean = false,
): Int {
    if (blankLast) {
        if (a.isBlank && b.isBlank) return 0
        if (a.isBlank) return 1
        if (b.isBlank) return -1
    }
    val cmp = if (a.bucketOrder != b.bucketOrder) {
        a.bucketOrder.compareTo(b.bucketOrder)
    } else {
        val collator = when {
            indexLocale == BookshelfIndexLocale.Japanese ||
                a.bucketOrder in PINYIN_BUCKET_ORDER_KANA_BASE..PINYIN_BUCKET_ORDER_KANA_END ->
                BookshelfJapaneseCollator.get()
            else -> BookshelfPinyinCollator.get()
        }
        compareNaturalBookshelfText(a.normalizedKey, b.normalizedKey, collator)
    }
    return if (descending) -cmp else cmp
}

private fun sortSeriesBooks(
    books: List<Book>,
    indexLocale: BookshelfIndexLocale,
    textBucketResolver: BookshelfTextBucketResolver,
    tieBreakById: Boolean = false,
): List<Book> {
    if (books.size <= 1) return books
    val keys = Array(books.size) { index ->
        val book = books[index]
        SeriesBookSortEntry(
            book = book,
            position = book.seriesPosition,
            titleKey = precomputeTextSortKey(resolveBookSortText(book, BookshelfSortBy.Title, indexLocale), textBucketResolver),
        )
    }
    keys.sortWith { a, b ->
        val posCmp = compareValues(a.position == null, b.position == null).let { nullCmp ->
            if (nullCmp != 0) nullCmp else compareValues(a.position, b.position)
        }
        if (posCmp != 0) return@sortWith posCmp
        val titleCmp = comparePrecomputedTextKeys(a.titleKey, b.titleKey, indexLocale)
        if (titleCmp != 0 || !tieBreakById) titleCmp else a.book.id.compareTo(b.book.id)
    }
    return List(keys.size) { keys[it].book }
}

private class SeriesBookSortEntry(
    val book: Book,
    val position: Float?,
    val titleKey: PrecomputedTextSortKey,
)

private class BookSortEntry(
    val book: Book,
    val relevance: Int,
    val primaryText: PrecomputedTextSortKey?,
    val titleText: PrecomputedTextSortKey,
    val publishDateKey: PublishDateSortKey?,
    val epochMillis: Long,
    val progress: Float?,
)

/**
 * 预计算排序键批量排序（Schwartzian Transform），将文本归一化、分桶与日期正则解析从 O(N log N) 降至 O(N)。
 */
fun sortBookshelfBooks(
    books: List<Book>,
    sortBy: BookshelfSortBy,
    sortOrder: BookshelfSortOrder,
    indexLocale: BookshelfIndexLocale = resolveBookshelfIndexLocale(),
    textBucketResolver: BookshelfTextBucketResolver = bookshelfTextBucketResolver(indexLocale),
    readingProgressByBookId: Map<Long, Float> = emptyMap(),
    relevanceScores: Map<Long, Int> = emptyMap(),
    randomSeed: Long = 0L,
): List<Book> {
    if (books.size <= 1) return books
    val hasRelevance = relevanceScores.isNotEmpty()
    if (sortOrder == BookshelfSortOrder.Random) {
        val keys = Array(books.size) { index ->
            val book = books[index]
            RandomBookSortEntry(
                book = book,
                relevance = if (hasRelevance) relevanceScores[book.id] ?: 0 else 0,
                hash = randomBookSortHash(book.id, randomSeed),
            )
        }
        keys.sortWith { a, b ->
            if (hasRelevance) {
                val relCmp = b.relevance.compareTo(a.relevance)
                if (relCmp != 0) return@sortWith relCmp
            }
            val hashCmp = a.hash.compareTo(b.hash)
            if (hashCmp != 0) hashCmp else a.book.id.compareTo(b.book.id)
        }
        return List(keys.size) { keys[it].book }
    }
    val descending = sortOrder == BookshelfSortOrder.Descending
    val entries = Array(books.size) { index ->
        val book = books[index]
        val titleKey = precomputeTextSortKey(resolveBookSortText(book, BookshelfSortBy.Title, indexLocale), textBucketResolver)
        val primaryText = when (sortBy) {
            BookshelfSortBy.Title -> titleKey
            BookshelfSortBy.FileName,
            BookshelfSortBy.Author,
            BookshelfSortBy.Series ->
                precomputeTextSortKey(resolveBookSortText(book, sortBy, indexLocale), textBucketResolver)
            else -> null
        }
        BookSortEntry(
            book = book,
            relevance = if (hasRelevance) relevanceScores[book.id] ?: 0 else 0,
            primaryText = primaryText,
            titleText = titleKey,
            publishDateKey = if (sortBy == BookshelfSortBy.PublishDate) parsePublishDateSortKey(book.publishDate) else null,
            epochMillis = when (sortBy) {
                BookshelfSortBy.DateAdded -> book.createdAt
                BookshelfSortBy.LastRead -> book.lastReadAt
                BookshelfSortBy.WordCount -> book.wordCount
                BookshelfSortBy.FileSize -> book.fileSize
                else -> 0L
            },
            progress = if (sortBy == BookshelfSortBy.ReadingProgress) readingProgressByBookId[book.id] else null,
        )
    }
    entries.sortWith { a, b ->
        compareBookSortEntries(a, b, sortBy, descending, indexLocale, hasRelevance)
    }
    return List(entries.size) { entries[it].book }
}

private fun compareBookSortEntries(
    a: BookSortEntry,
    b: BookSortEntry,
    sortBy: BookshelfSortBy,
    descending: Boolean,
    indexLocale: BookshelfIndexLocale,
    hasRelevance: Boolean,
): Int {
    if (hasRelevance) {
        val relCmp = b.relevance.compareTo(a.relevance)
        if (relCmp != 0) return relCmp
    }
    val primary = when (sortBy) {
        BookshelfSortBy.Title -> comparePrecomputedTextKeys(
            a = a.titleText,
            b = b.titleText,
            indexLocale = indexLocale,
            descending = descending,
            blankLast = false,
        )
        BookshelfSortBy.FileName,
        BookshelfSortBy.Author -> comparePrecomputedTextKeys(
            a = a.primaryText!!,
            b = b.primaryText!!,
            indexLocale = indexLocale,
            descending = descending,
            blankLast = true,
        )
        BookshelfSortBy.Series -> compareSeriesSortEntries(a, b, indexLocale, descending)
        BookshelfSortBy.DateAdded,
        BookshelfSortBy.LastRead -> compareEpochMillis(a.epochMillis, b.epochMillis, descending = descending)
        BookshelfSortBy.WordCount,
        BookshelfSortBy.FileSize -> comparePositiveMetric(a.epochMillis, b.epochMillis, descending = descending)
        BookshelfSortBy.PublishDate -> comparePublishDateKeys(a.publishDateKey, b.publishDateKey, descending = descending)
        BookshelfSortBy.ReadingProgress -> compareReadingProgress(a.progress, b.progress, descending = descending)
    }
    if (primary != 0) return primary
    val titleCmp = comparePrecomputedTextKeys(a.titleText, b.titleText, indexLocale)
    return if (titleCmp != 0) titleCmp else a.book.id.compareTo(b.book.id)
}

private fun compareSeriesSortEntries(
    a: BookSortEntry,
    b: BookSortEntry,
    indexLocale: BookshelfIndexLocale,
    descending: Boolean,
): Int {
    val seriesCmp = comparePrecomputedTextKeys(
        a = a.primaryText!!,
        b = b.primaryText!!,
        indexLocale = indexLocale,
        descending = descending,
        blankLast = true,
    )
    if (seriesCmp != 0) return seriesCmp
    return if (!a.book.series.isNullOrBlank() && !b.book.series.isNullOrBlank()) {
        compareSeriesPositions(a.book.seriesPosition, b.book.seriesPosition, descending = descending)
    } else {
        0
    }
}

private class RandomBookSortEntry(
    val book: Book,
    val relevance: Int,
    val hash: Long,
)

private class GroupSortEntry(
    val group: BookGroup,
    val primaryText: PrecomputedTextSortKey?,
    val nameText: PrecomputedTextSortKey,
    val epochMillis: Long,
    val publishDateKey: PublishDateSortKey?,
    val avgProgress: Float,
)

private fun sortBookGroups(
    groups: List<BookGroup>,
    settings: BookshelfSettings,
    readingProgressByBookId: Map<Long, Float>,
    indexLocale: BookshelfIndexLocale,
    textBucketResolver: BookshelfTextBucketResolver,
    randomSeed: Long = 0L,
): List<BookGroup> {
    if (groups.size <= 1) return groups
    val sortOrder = settings.effectiveSortOrder
    if (sortOrder == BookshelfSortOrder.Random) {
        return groups.sortedWith { a, b ->
            val hashCmp = randomGroupSortHash(a.type, a.key, randomSeed)
                .compareTo(randomGroupSortHash(b.type, b.key, randomSeed))
            if (hashCmp != 0) hashCmp else a.key.compareTo(b.key)
        }
    }
    val descending = sortOrder == BookshelfSortOrder.Descending
    val sortBy = settings.effectiveSortBy
    val entries = Array(groups.size) { index ->
        buildGroupSortEntry(
            group = groups[index],
            sortBy = sortBy,
            readingProgressByBookId = readingProgressByBookId,
            indexLocale = indexLocale,
            textBucketResolver = textBucketResolver,
        )
    }
    entries.sortWith { a, b ->
        compareGroupSortEntries(a, b, sortBy, descending, indexLocale)
    }
    return List(entries.size) { entries[it].group }
}

private fun buildGroupSortEntry(
    group: BookGroup,
    sortBy: BookshelfSortBy,
    readingProgressByBookId: Map<Long, Float>,
    indexLocale: BookshelfIndexLocale,
    textBucketResolver: BookshelfTextBucketResolver,
): GroupSortEntry {
    val nameKey = precomputeTextSortKey(group.name, textBucketResolver)
    val primaryText = when (sortBy) {
        BookshelfSortBy.Title, BookshelfSortBy.FileName -> nameKey
        BookshelfSortBy.Author, BookshelfSortBy.Series ->
            precomputeTextSortKey(resolveGroupSortText(group, sortBy, indexLocale), textBucketResolver)
        else -> null
    }
    val epochMillis = when (sortBy) {
        BookshelfSortBy.DateAdded -> group.books.maxOfOrNull { it.createdAt } ?: 0L
        BookshelfSortBy.LastRead -> group.books.maxOfOrNull { it.lastReadAt } ?: 0L
        BookshelfSortBy.WordCount -> groupTotalWordCount(group.books)
        BookshelfSortBy.FileSize -> groupTotalFileSize(group.books)
        else -> 0L
    }
    val publishDateKey = if (sortBy == BookshelfSortBy.PublishDate) {
        group.books.mapNotNull { parsePublishDateSortKey(it.publishDate) }.maxOrNull()
    } else {
        null
    }
    val avgProgress = if (sortBy == BookshelfSortBy.ReadingProgress) {
        groupAverageReadingProgress(group.books, readingProgressByBookId)
    } else {
        0f
    }
    return GroupSortEntry(
        group = group,
        primaryText = primaryText,
        nameText = nameKey,
        epochMillis = epochMillis,
        publishDateKey = publishDateKey,
        avgProgress = avgProgress,
    )
}

private fun compareGroupSortEntries(
    a: GroupSortEntry,
    b: GroupSortEntry,
    sortBy: BookshelfSortBy,
    descending: Boolean,
    indexLocale: BookshelfIndexLocale,
): Int {
    val primary = when (sortBy) {
        BookshelfSortBy.Title, BookshelfSortBy.FileName -> comparePrecomputedTextKeys(
            a = a.primaryText!!,
            b = b.primaryText!!,
            indexLocale = indexLocale,
            descending = descending,
            blankLast = false,
        )
        BookshelfSortBy.Author, BookshelfSortBy.Series -> comparePrecomputedTextKeys(
            a = a.primaryText!!,
            b = b.primaryText!!,
            indexLocale = indexLocale,
            descending = descending,
            blankLast = true,
        )
        BookshelfSortBy.DateAdded,
        BookshelfSortBy.LastRead -> compareEpochMillis(a.epochMillis, b.epochMillis, descending = descending)
        BookshelfSortBy.WordCount,
        BookshelfSortBy.FileSize -> comparePositiveMetric(a.epochMillis, b.epochMillis, descending = descending)
        BookshelfSortBy.PublishDate -> comparePublishDateKeys(a.publishDateKey, b.publishDateKey, descending = descending)
        BookshelfSortBy.ReadingProgress -> compareReadingProgress(a.avgProgress, b.avgProgress, descending = descending)
    }
    return if (primary != 0) primary else comparePrecomputedTextKeys(a.nameText, b.nameText, indexLocale)
}

fun groupAverageReadingProgress(
    books: List<Book>,
    readingProgressByBookId: Map<Long, Float>,
): Float {
    if (books.isEmpty()) return 0f
    var sum = 0f
    for (book in books) {
        val value = readingProgressByBookId[book.id]
        if (value != null && value.isFinite()) {
            sum += value.coerceIn(0f, 1f)
        }
    }
    return (sum / books.size).coerceIn(0f, 1f)
}

fun compareReadingProgress(a: Float?, b: Float?, descending: Boolean): Int {
    val normA = a?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
    val normB = b?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
    return if (descending) normB.compareTo(normA) else normA.compareTo(normB)
}

fun groupTotalWordCount(books: List<Book>): Long {
    var total = 0L
    for (book in books) {
        if (book.wordCount > 0L) total += book.wordCount
    }
    return total
}

fun groupTotalFileSize(books: List<Book>): Long {
    var total = 0L
    for (book in books) {
        if (book.fileSize > 0L) total += book.fileSize
    }
    return total
}

fun comparePositiveMetric(a: Long, b: Long, descending: Boolean): Int {
    val validA = a > 0L
    val validB = b > 0L
    if (!validA && !validB) return 0
    if (!validA) return 1
    if (!validB) return -1
    return if (descending) b.compareTo(a) else a.compareTo(b)
}

fun compareEpochMillis(a: Long, b: Long, descending: Boolean): Int {
    val validA = a > 0L
    val validB = b > 0L
    if (!validA && !validB) return 0
    if (!validA) return 1
    if (!validB) return -1
    return if (descending) b.compareTo(a) else a.compareTo(b)
}

/**
 * 云端同步操作结果状态。
 */
sealed interface CloudSyncOutcome {
    data object Skipped : CloudSyncOutcome
    data object Success : CloudSyncOutcome
    data class Failed(val message: String?) : CloudSyncOutcome
}

/**
 * 扩展在线连载批量追更结果状态。
 */
sealed interface RemoteUpdateBatchOutcome {
    data object Skipped : RemoteUpdateBatchOutcome
    data class Completed(
        val checkedCount: Int,
        val updatedBookCount: Int,
        val failedCount: Int = 0,
        val rateLimitedCount: Int = 0,
    ) : RemoteUpdateBatchOutcome
    data class Failed(val message: String?) : RemoteUpdateBatchOutcome
}

/**
 * 书架刷新任务聚合概要。
 */
data class BookshelfRefreshSummary(
    val cloudSyncOutcome: CloudSyncOutcome = CloudSyncOutcome.Skipped,
    val remoteUpdateOutcome: RemoteUpdateBatchOutcome = RemoteUpdateBatchOutcome.Skipped,
    val silent: Boolean = false,
)
