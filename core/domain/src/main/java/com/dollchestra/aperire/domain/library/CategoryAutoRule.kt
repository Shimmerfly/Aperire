package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.extractOriginalDirectoryName
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import java.util.Locale
import java.util.regex.PatternSyntaxException
import kotlinx.serialization.Serializable

private val SUBJECT_DELIMITER_REGEX = Regex("[,，;；/｜|]+")
private const val ENUM_VALUE_DELIMITER = ","

@Serializable
enum class CategoryRuleMatchMode {
    ALL,
    ANY
}

@Serializable
enum class CategoryMembershipFilter {
    Uncategorized,
    Categorized;

    val ruleValue: String
        get() = name.lowercase(Locale.ROOT)

    companion object {
        fun fromRuleValue(raw: String): CategoryMembershipFilter? {
            val cleaned = raw.trim().lowercase(Locale.ROOT)
            return entries.firstOrNull { it.ruleValue == cleaned }
        }
    }
}

@Serializable
enum class CategoryRuleField {
    Author,
    Subject,
    Title,
    Series,
    Publisher,
    Format,
    SourcePath,
    ImportOrigin,
    ReadingStatus,
    CategoryStatus;

    val supportedOperators: List<CategoryRuleOperator>
        get() = when (this) {
            CategoryStatus -> listOf(CategoryRuleOperator.EQUALS)
            Format,
            ImportOrigin,
            ReadingStatus -> listOf(CategoryRuleOperator.EQUALS, CategoryRuleOperator.NOT_EQUALS)
            else -> listOf(
                CategoryRuleOperator.CONTAINS,
                CategoryRuleOperator.EQUALS,
                CategoryRuleOperator.NOT_CONTAINS,
                CategoryRuleOperator.REGEX,
                CategoryRuleOperator.IS_EMPTY,
                CategoryRuleOperator.IS_NOT_EMPTY
            )
        }

    fun toAliasScope(): GroupAliasScope? = when (this) {
        Author -> GroupAliasScope.Author
        Series -> GroupAliasScope.Series
        else -> null
    }
}

@Serializable
enum class CategoryRuleOperator {
    CONTAINS,
    EQUALS,
    NOT_EQUALS,
    NOT_CONTAINS,
    REGEX,
    IS_EMPTY,
    IS_NOT_EMPTY;

    val requiresValue: Boolean
        get() = this != IS_EMPTY && this != IS_NOT_EMPTY
}

@Serializable
data class CategoryRuleCondition(
    val field: CategoryRuleField = CategoryRuleField.Author,
    val operator: CategoryRuleOperator = CategoryRuleOperator.CONTAINS,
    val value: String = ""
) {
    val trimmedValue: String
        get() = value.trim()

    val isEffective: Boolean
        get() {
            if (!operator.requiresValue) {
                return operator in this.field.supportedOperators
            }
            return when (this.field) {
                CategoryRuleField.Format -> parseFormatExtensions(trimmedValue).isNotEmpty()
                CategoryRuleField.ImportOrigin -> parseImportOriginRuleValues(trimmedValue).isNotEmpty()
                CategoryRuleField.ReadingStatus -> parseReadingStatusRuleValues(trimmedValue).isNotEmpty()
                CategoryRuleField.CategoryStatus -> CategoryMembershipFilter.fromRuleValue(trimmedValue) != null
                else -> trimmedValue.isNotEmpty()
            }
        }

    fun isRegexInvalid(): Boolean {
        if (operator != CategoryRuleOperator.REGEX || trimmedValue.isEmpty()) return false
        return compileRegexOrNull(trimmedValue) == null
    }

    fun normalized(): CategoryRuleCondition? {
        val safeOperator = if (operator in field.supportedOperators) {
            operator
        } else {
            field.supportedOperators.first()
        }
        if (!safeOperator.requiresValue) {
            return CategoryRuleCondition(
                field = field,
                operator = safeOperator,
                value = ""
            )
        }
        val cleaned = trimmedValue
        if (cleaned.isEmpty()) return null
        val normalizedValue = when (field) {
            CategoryRuleField.Format -> parseFormatExtensions(cleaned)
                .takeIf { it.isNotEmpty() }
                ?.joinToString(ENUM_VALUE_DELIMITER)
                ?: return null
            CategoryRuleField.ImportOrigin -> parseImportOriginRuleValues(cleaned)
                .takeIf { it.isNotEmpty() }
                ?.joinToString(ENUM_VALUE_DELIMITER) { it.ruleValue }
                ?: return null
            CategoryRuleField.ReadingStatus -> parseReadingStatusRuleValues(cleaned)
                .takeIf { it.isNotEmpty() }
                ?.joinToString(ENUM_VALUE_DELIMITER) { it.ruleValue }
                ?: return null
            CategoryRuleField.CategoryStatus -> CategoryMembershipFilter.fromRuleValue(cleaned)?.ruleValue ?: return null
            else -> cleaned
        }
        return CategoryRuleCondition(
            field = field,
            operator = safeOperator,
            value = normalizedValue
        )
    }

    fun matches(
        book: Book,
        progress: ReadingProgress?,
        aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
        mergeCjkVariants: Boolean = true,
        isCategorized: Boolean = false
    ): Boolean = matches(
        book = book,
        readingStatus = book.resolveReadingStatus(progress),
        aliasIndex = aliasIndex,
        mergeCjkVariants = mergeCjkVariants,
        isCategorized = isCategorized
    )

    fun matches(
        book: Book,
        readingStatus: BookshelfReadingStatusFilter? = null,
        aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
        mergeCjkVariants: Boolean = true,
        isCategorized: Boolean = false
    ): Boolean = compile(aliasIndex = aliasIndex, mergeCjkVariants = mergeCjkVariants).matches(
        book = book,
        readingStatus = readingStatus,
        isCategorized = isCategorized
    )

    internal fun compile(
        aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
        mergeCjkVariants: Boolean = true
    ): CompiledCategoryCondition = CompiledCategoryCondition.from(
        condition = this,
        aliasIndex = aliasIndex,
        mergeCjkVariants = mergeCjkVariants
    )
}

internal class CompiledCategoryCondition private constructor(
    private val field: CategoryRuleField,
    private val operator: CategoryRuleOperator,
    private val hasTarget: Boolean,
    private val aliasIndex: GroupAliasIndex,
    private val mergeCjkVariants: Boolean,
    private val compiledRegex: Regex? = null,
    private val normalizedTarget: String = "",
    private val aliasTargetVariants: Collection<String> = emptySet(),
    private val aliasTargetKey: String = "",
    private val formatTargets: Set<String> = emptySet(),
    private val originTargets: Set<BookImportOrigin> = emptySet(),
    private val readingStatusTargets: Set<BookshelfReadingStatusFilter> = emptySet(),
    private val categoryStatusTarget: CategoryMembershipFilter? = null
) {
    fun matches(
        book: Book,
        readingStatus: BookshelfReadingStatusFilter? = null,
        isCategorized: Boolean = false
    ): Boolean {
        if (!operator.requiresValue) {
            return matchPresence(book)
        }
        if (!hasTarget) return false
        return when (field) {
            CategoryRuleField.Author -> {
                val candidates = buildList {
                    addAll(book.authors)
                    book.author?.trim()?.takeIf { it.isNotEmpty() && it !in book.authors }?.let(::add)
                }
                matchAliasAwareValues(
                    candidates = candidates,
                    scope = GroupAliasScope.Author
                )
            }
            CategoryRuleField.Subject -> matchMultiValues(book.subjectList)
            CategoryRuleField.Title -> matchSingleValue(book.title)
            CategoryRuleField.Series -> matchAliasAwareValue(
                candidate = book.series,
                scope = GroupAliasScope.Series
            )
            CategoryRuleField.Publisher -> matchSingleValue(book.publisher)
            CategoryRuleField.Format -> matchFormat(book)
            CategoryRuleField.SourcePath -> matchSourcePath(book)
            CategoryRuleField.ImportOrigin -> matchImportOrigin(book)
            CategoryRuleField.ReadingStatus -> matchReadingStatus(book, readingStatus)
            CategoryRuleField.CategoryStatus -> matchCategoryStatus(isCategorized)
        }
    }

    private fun matchPresence(book: Book): Boolean {
        val isEmpty = when (field) {
            CategoryRuleField.Author -> book.authors.isEmpty()
            CategoryRuleField.Subject -> book.subjectList.isEmpty()
            CategoryRuleField.Title -> book.title.isBlank()
            CategoryRuleField.Series -> book.series.isNullOrBlank()
            CategoryRuleField.Publisher -> book.publisher.isNullOrBlank()
            CategoryRuleField.SourcePath -> book.originalFileName.isBlank() &&
                book.extractOriginalDirectoryName().isNullOrBlank()
            else -> false
        }
        return when (operator) {
            CategoryRuleOperator.IS_EMPTY -> isEmpty
            CategoryRuleOperator.IS_NOT_EMPTY -> !isEmpty
            else -> false
        }
    }

    private fun matchFormat(book: Book): Boolean {
        if (formatTargets.isEmpty()) return false
        val actual = book.format.trim().lowercase(Locale.ROOT)
        return applyEqualityOperator(actual in formatTargets)
    }

    private fun matchSourcePath(book: Book): Boolean {
        val candidates = buildList {
            book.originalFileName.trim().takeIf { it.isNotEmpty() }?.let(::add)
            book.extractOriginalDirectoryName()?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
        }
        return matchMultiValues(candidates)
    }

    private fun matchImportOrigin(book: Book): Boolean {
        if (originTargets.isEmpty()) return false
        return applyEqualityOperator(book.resolveImportOrigin() in originTargets)
    }

    private fun matchReadingStatus(
        book: Book,
        readingStatus: BookshelfReadingStatusFilter?
    ): Boolean {
        if (readingStatusTargets.isEmpty()) return false
        val actual = readingStatus ?: book.resolveReadingStatus(null)
        return applyEqualityOperator(actual in readingStatusTargets)
    }

    private fun matchCategoryStatus(isCategorized: Boolean): Boolean {
        val expected = categoryStatusTarget ?: return false
        val matchesExpected = when (expected) {
            CategoryMembershipFilter.Uncategorized -> !isCategorized
            CategoryMembershipFilter.Categorized -> isCategorized
        }
        return applyEqualityOperator(matchesExpected)
    }

    private fun applyEqualityOperator(matchesExpected: Boolean): Boolean = when (operator) {
        CategoryRuleOperator.NOT_EQUALS -> !matchesExpected
        else -> matchesExpected
    }

    private fun matchAliasAwareValues(
        candidates: List<String>,
        scope: GroupAliasScope
    ): Boolean {
        val cleaned = candidates.mapNotNull { it.trim().takeIf(String::isNotEmpty) }
        if (cleaned.isEmpty()) {
            return operator == CategoryRuleOperator.NOT_EQUALS || operator == CategoryRuleOperator.NOT_CONTAINS
        }
        return when (operator) {
            CategoryRuleOperator.NOT_EQUALS,
            CategoryRuleOperator.NOT_CONTAINS -> cleaned.all { matchAliasAwareValue(it, scope) }
            else -> cleaned.any { matchAliasAwareValue(it, scope) }
        }
    }

    private fun matchAliasAwareValue(
        candidate: String?,
        scope: GroupAliasScope
    ): Boolean {
        val cleanCandidate = candidate?.trim()?.takeIf { it.isNotEmpty() }
        if (operator == CategoryRuleOperator.REGEX) {
            val regex = compiledRegex ?: return false
            if (cleanCandidate == null) return false
            if (regex.containsMatchIn(cleanCandidate)) return true
            val identity = aliasIndex.resolveGroupIdentity(scope, cleanCandidate, mergeCjkVariants)
            identity.matchedRule?.let { rule ->
                if (regex.containsMatchIn(rule.canonicalName) || rule.aliases.any { regex.containsMatchIn(it) }) {
                    return true
                }
            }
            return aliasIndex.searchVariantsFor(scope, cleanCandidate, mergeCjkVariants)
                .any { regex.containsMatchIn(it) }
        }

        if (cleanCandidate == null) {
            return operator == CategoryRuleOperator.NOT_EQUALS || operator == CategoryRuleOperator.NOT_CONTAINS
        }

        val candidateVariants = aliasIndex.searchVariantsFor(scope, cleanCandidate, mergeCjkVariants)
        val candidateKey = aliasIndex.resolveGroupIdentity(scope, cleanCandidate, mergeCjkVariants).key
        val sameIdentity = candidateKey.isNotEmpty() && candidateKey == aliasTargetKey

        val matchesEqual = sameIdentity ||
            candidateVariants.any { cv -> aliasTargetVariants.any { tv -> cv == tv } }
        val matchesContains = sameIdentity ||
            candidateVariants.any { cv -> aliasTargetVariants.any { tv -> cv.contains(tv) } }

        return when (operator) {
            CategoryRuleOperator.EQUALS -> matchesEqual
            CategoryRuleOperator.NOT_EQUALS -> !matchesEqual
            CategoryRuleOperator.CONTAINS -> matchesContains
            CategoryRuleOperator.NOT_CONTAINS -> !matchesContains
            CategoryRuleOperator.REGEX,
            CategoryRuleOperator.IS_EMPTY,
            CategoryRuleOperator.IS_NOT_EMPTY -> false
        }
    }

    private fun matchSingleValue(candidate: String?): Boolean {
        val cleanCandidate = candidate?.trim()?.takeIf { it.isNotEmpty() }
        if (operator == CategoryRuleOperator.REGEX) {
            val regex = compiledRegex ?: return false
            if (cleanCandidate == null) return false
            if (regex.containsMatchIn(cleanCandidate)) return true
            if (!mergeCjkVariants) return false
            val normalizedCandidate = normalizeSearchField(cleanCandidate, mergeCjkVariants = true)
            return normalizedCandidate.isNotEmpty() && regex.containsMatchIn(normalizedCandidate)
        }
        if (cleanCandidate == null) {
            return operator == CategoryRuleOperator.NOT_EQUALS || operator == CategoryRuleOperator.NOT_CONTAINS
        }
        val normCandidate = normalizeSearchField(cleanCandidate, mergeCjkVariants)
        return when (operator) {
            CategoryRuleOperator.CONTAINS -> normCandidate.contains(normalizedTarget)
            CategoryRuleOperator.EQUALS -> normCandidate == normalizedTarget
            CategoryRuleOperator.NOT_EQUALS -> normCandidate != normalizedTarget
            CategoryRuleOperator.NOT_CONTAINS -> !normCandidate.contains(normalizedTarget)
            CategoryRuleOperator.REGEX,
            CategoryRuleOperator.IS_EMPTY,
            CategoryRuleOperator.IS_NOT_EMPTY -> false
        }
    }

    private fun matchMultiValues(candidates: List<String>): Boolean {
        if (operator == CategoryRuleOperator.REGEX) {
            val regex = compiledRegex ?: return false
            return candidates.any { raw ->
                regex.containsMatchIn(raw) ||
                    (mergeCjkVariants && regex.containsMatchIn(normalizeSearchField(raw, mergeCjkVariants = true)))
            }
        }
        val normCandidates = candidates.map { normalizeSearchField(it, mergeCjkVariants) }
        return when (operator) {
            CategoryRuleOperator.CONTAINS -> normCandidates.any { it.contains(normalizedTarget) }
            CategoryRuleOperator.EQUALS -> normCandidates.any { it == normalizedTarget }
            CategoryRuleOperator.NOT_EQUALS -> normCandidates.none { it == normalizedTarget }
            CategoryRuleOperator.NOT_CONTAINS -> normCandidates.none { it.contains(normalizedTarget) }
            CategoryRuleOperator.REGEX,
            CategoryRuleOperator.IS_EMPTY,
            CategoryRuleOperator.IS_NOT_EMPTY -> false
        }
    }

    companion object {
        fun from(
            condition: CategoryRuleCondition,
            aliasIndex: GroupAliasIndex,
            mergeCjkVariants: Boolean
        ): CompiledCategoryCondition {
            val target = condition.trimmedValue
            if (!condition.operator.requiresValue || target.isEmpty()) {
                return CompiledCategoryCondition(
                    field = condition.field,
                    operator = condition.operator,
                    hasTarget = target.isNotEmpty(),
                    aliasIndex = aliasIndex,
                    mergeCjkVariants = mergeCjkVariants
                )
            }
            if (condition.operator == CategoryRuleOperator.REGEX) {
                return CompiledCategoryCondition(
                    field = condition.field,
                    operator = condition.operator,
                    hasTarget = true,
                    aliasIndex = aliasIndex,
                    mergeCjkVariants = mergeCjkVariants,
                    compiledRegex = compileRegexOrNull(target)
                )
            }
            return compileValueCondition(
                condition = condition,
                target = target,
                aliasIndex = aliasIndex,
                mergeCjkVariants = mergeCjkVariants
            )
        }

        private fun compileValueCondition(
            condition: CategoryRuleCondition,
            target: String,
            aliasIndex: GroupAliasIndex,
            mergeCjkVariants: Boolean
        ): CompiledCategoryCondition {
            val scope = condition.field.toAliasScope()
            return when {
                scope != null -> CompiledCategoryCondition(
                    field = condition.field,
                    operator = condition.operator,
                    hasTarget = true,
                    aliasIndex = aliasIndex,
                    mergeCjkVariants = mergeCjkVariants,
                    aliasTargetVariants = aliasIndex.searchVariantsFor(scope, target, mergeCjkVariants),
                    aliasTargetKey = aliasIndex.resolveGroupIdentity(scope, target, mergeCjkVariants).key
                )
                condition.field == CategoryRuleField.Format -> buildEnumOrText(
                    condition, aliasIndex, mergeCjkVariants, formatTargets = parseFormatExtensions(target)
                )
                condition.field == CategoryRuleField.ImportOrigin -> buildEnumOrText(
                    condition, aliasIndex, mergeCjkVariants, originTargets = parseImportOriginRuleValues(target)
                )
                condition.field == CategoryRuleField.ReadingStatus -> buildEnumOrText(
                    condition, aliasIndex, mergeCjkVariants, readingStatusTargets = parseReadingStatusRuleValues(target)
                )
                condition.field == CategoryRuleField.CategoryStatus -> buildEnumOrText(
                    condition, aliasIndex, mergeCjkVariants,
                    categoryStatusTarget = CategoryMembershipFilter.fromRuleValue(target)
                )
                else -> buildEnumOrText(
                    condition, aliasIndex, mergeCjkVariants,
                    normalizedTarget = normalizeSearchField(target, mergeCjkVariants)
                )
            }
        }

        private fun buildEnumOrText(
            condition: CategoryRuleCondition,
            aliasIndex: GroupAliasIndex,
            mergeCjkVariants: Boolean,
            normalizedTarget: String = "",
            formatTargets: Set<String> = emptySet(),
            originTargets: Set<BookImportOrigin> = emptySet(),
            readingStatusTargets: Set<BookshelfReadingStatusFilter> = emptySet(),
            categoryStatusTarget: CategoryMembershipFilter? = null
        ): CompiledCategoryCondition = CompiledCategoryCondition(
            field = condition.field,
            operator = condition.operator,
            hasTarget = true,
            aliasIndex = aliasIndex,
            mergeCjkVariants = mergeCjkVariants,
            normalizedTarget = normalizedTarget,
            formatTargets = formatTargets,
            originTargets = originTargets,
            readingStatusTargets = readingStatusTargets,
            categoryStatusTarget = categoryStatusTarget
        )
    }
}

class CompiledCategoryAutoRule internal constructor(
    private val enabled: Boolean,
    private val matchMode: CategoryRuleMatchMode,
    private val conditions: List<CompiledCategoryCondition>
) {
    val isActive: Boolean
        get() = enabled && conditions.isNotEmpty()

    fun matches(
        book: Book,
        readingStatus: BookshelfReadingStatusFilter? = null,
        isCategorized: Boolean = false
    ): Boolean {
        if (!isActive) return false
        return when (matchMode) {
            CategoryRuleMatchMode.ALL -> conditions.all {
                it.matches(book = book, readingStatus = readingStatus, isCategorized = isCategorized)
            }
            CategoryRuleMatchMode.ANY -> conditions.any {
                it.matches(book = book, readingStatus = readingStatus, isCategorized = isCategorized)
            }
        }
    }
}

@Serializable
data class CategoryAutoRule(
    val enabled: Boolean = true,
    val matchMode: CategoryRuleMatchMode = CategoryRuleMatchMode.ALL,
    val conditions: List<CategoryRuleCondition> = emptyList()
) {
    val effectiveConditions: List<CategoryRuleCondition>
        get() = conditions.filter { it.isEffective }

    val isActive: Boolean
        get() = enabled && effectiveConditions.isNotEmpty()

    val usesCategoryStatus: Boolean
        get() = effectiveConditions.any { it.field == CategoryRuleField.CategoryStatus }

    fun hasInvalidRegex(): Boolean = conditions.any { it.isRegexInvalid() }

    fun normalized(): CategoryAutoRule? {
        val cleaned = conditions.mapNotNull { it.normalized() }
        if (cleaned.isEmpty()) return null
        return CategoryAutoRule(
            enabled = enabled,
            matchMode = matchMode,
            conditions = cleaned
        )
    }

    fun matches(
        book: Book,
        progress: ReadingProgress?,
        aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
        mergeCjkVariants: Boolean = true,
        isCategorized: Boolean = false
    ): Boolean = matches(
        book = book,
        readingStatus = book.resolveReadingStatus(progress),
        aliasIndex = aliasIndex,
        mergeCjkVariants = mergeCjkVariants,
        isCategorized = isCategorized
    )

    fun compile(
        aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
        mergeCjkVariants: Boolean = true
    ): CompiledCategoryAutoRule = CompiledCategoryAutoRule(
        enabled = enabled,
        matchMode = matchMode,
        conditions = if (enabled) {
            effectiveConditions.map { it.compile(aliasIndex = aliasIndex, mergeCjkVariants = mergeCjkVariants) }
        } else {
            emptyList()
        }
    )

    fun matches(
        book: Book,
        readingStatus: BookshelfReadingStatusFilter? = null,
        aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
        mergeCjkVariants: Boolean = true,
        isCategorized: Boolean = false
    ): Boolean = compile(aliasIndex = aliasIndex, mergeCjkVariants = mergeCjkVariants).matches(
        book = book,
        readingStatus = readingStatus,
        isCategorized = isCategorized
    )
}

/**
 * 汇总已归属任意分类的书目集合（手动归类 ∪ 非 CategoryStatus 自动规则命中），
 * 为两阶段求值与编辑器「未分类」实时预览提供无环基准。
 */
fun resolveCategorizedBookIds(
    books: List<Book>,
    categories: List<Category>,
    manualCategoryBookMap: Map<Long, Set<Long>>,
    readingStatusByBookId: Map<Long, BookshelfReadingStatusFilter> = emptyMap(),
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    mergeCjkVariants: Boolean = true,
    excludingCategoryId: Long? = null
): Set<Long> {
    if (categories.isEmpty()) return emptySet()
    val categorized = HashSet<Long>()
    for (category in categories) {
        if (excludingCategoryId != null && category.id == excludingCategoryId) continue
        manualCategoryBookMap[category.id]?.let(categorized::addAll)
        val rule = category.autoRule?.takeIf { it.isActive && !it.usesCategoryStatus }
        if (rule != null) {
            collectMatchedBookIds(
                books = books,
                rule = rule,
                readingStatusByBookId = readingStatusByBookId,
                aliasIndex = aliasIndex,
                mergeCjkVariants = mergeCjkVariants,
                target = categorized,
                skipAlreadyInTarget = true
            )
        }
    }
    return categorized
}

/**
 * 计算各自定义分类的实时有效书目映射（手动归类 ∪ 自动规则实时命中）。
 *
 * 含 [CategoryRuleField.CategoryStatus] 条件的规则在第二阶段求值，避免自引用循环。
 */
fun resolveEffectiveCategoryBookMap(
    books: List<Book>,
    categories: List<Category>,
    manualCategoryBookMap: Map<Long, Set<Long>>,
    readingStatusByBookId: Map<Long, BookshelfReadingStatusFilter> = emptyMap(),
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    mergeCjkVariants: Boolean = true
): Map<Long, Set<Long>> {
    if (categories.isEmpty()) return manualCategoryBookMap
    val activeRules = categories.mapNotNull { category -> category.autoRule?.takeIf { it.isActive } }
    if (activeRules.isEmpty()) return manualCategoryBookMap

    val hasCategoryStatusRule = activeRules.any { it.usesCategoryStatus }
    val result = HashMap<Long, Set<Long>>(categories.size)
    val categorizedInPass1 = if (hasCategoryStatusRule) HashSet<Long>() else null

    applyDirectCategoryRules(
        books = books,
        categories = categories,
        manualCategoryBookMap = manualCategoryBookMap,
        readingStatusByBookId = readingStatusByBookId,
        aliasIndex = aliasIndex,
        mergeCjkVariants = mergeCjkVariants,
        result = result,
        categorizedInPass1 = categorizedInPass1
    )

    if (hasCategoryStatusRule) {
        applyCategoryStatusRules(
            books = books,
            categories = categories,
            manualCategoryBookMap = manualCategoryBookMap,
            readingStatusByBookId = readingStatusByBookId,
            aliasIndex = aliasIndex,
            mergeCjkVariants = mergeCjkVariants,
            categorizedSet = categorizedInPass1.orEmpty(),
            result = result
        )
    }

    return result
}

private fun applyDirectCategoryRules(
    books: List<Book>,
    categories: List<Category>,
    manualCategoryBookMap: Map<Long, Set<Long>>,
    readingStatusByBookId: Map<Long, BookshelfReadingStatusFilter>,
    aliasIndex: GroupAliasIndex,
    mergeCjkVariants: Boolean,
    result: MutableMap<Long, Set<Long>>,
    categorizedInPass1: MutableSet<Long>?
) {
    for (category in categories) {
        val manualIds = manualCategoryBookMap[category.id].orEmpty()
        if (categorizedInPass1 != null && manualIds.isNotEmpty()) {
            categorizedInPass1.addAll(manualIds)
        }
        val rule = category.autoRule?.takeIf { it.isActive }
        when {
            rule == null -> if (manualIds.isNotEmpty()) result[category.id] = manualIds
            rule.usesCategoryStatus -> Unit
            else -> {
                val combined = LinkedHashSet<Long>(manualIds)
                collectMatchedBookIds(
                    books = books,
                    rule = rule,
                    readingStatusByBookId = readingStatusByBookId,
                    aliasIndex = aliasIndex,
                    mergeCjkVariants = mergeCjkVariants,
                    target = combined,
                    alsoAddTo = categorizedInPass1
                )
                if (combined.isNotEmpty()) {
                    result[category.id] = combined
                }
            }
        }
    }
}

private fun applyCategoryStatusRules(
    books: List<Book>,
    categories: List<Category>,
    manualCategoryBookMap: Map<Long, Set<Long>>,
    readingStatusByBookId: Map<Long, BookshelfReadingStatusFilter>,
    aliasIndex: GroupAliasIndex,
    mergeCjkVariants: Boolean,
    categorizedSet: Set<Long>,
    result: MutableMap<Long, Set<Long>>
) {
    for (category in categories) {
        val rule = category.autoRule?.takeIf { it.isActive && it.usesCategoryStatus } ?: continue
        val combined = LinkedHashSet<Long>(manualCategoryBookMap[category.id].orEmpty())
        collectMatchedBookIds(
            books = books,
            rule = rule,
            readingStatusByBookId = readingStatusByBookId,
            aliasIndex = aliasIndex,
            mergeCjkVariants = mergeCjkVariants,
            categorizedSet = categorizedSet,
            target = combined
        )
        if (combined.isNotEmpty()) {
            result[category.id] = combined
        }
    }
}

private fun collectMatchedBookIds(
    books: List<Book>,
    rule: CategoryAutoRule,
    readingStatusByBookId: Map<Long, BookshelfReadingStatusFilter>,
    aliasIndex: GroupAliasIndex,
    mergeCjkVariants: Boolean,
    target: MutableSet<Long>,
    alsoAddTo: MutableSet<Long>? = null,
    categorizedSet: Set<Long>? = null,
    skipAlreadyInTarget: Boolean = false
) {
    val compiled = rule.compile(aliasIndex = aliasIndex, mergeCjkVariants = mergeCjkVariants)
    if (!compiled.isActive) return
    for (book in books) {
        if (skipAlreadyInTarget && book.id in target) continue
        val status = readingStatusByBookId[book.id] ?: book.resolveReadingStatus(null)
        val isCategorized = categorizedSet != null && book.id in categorizedSet
        if (
            compiled.matches(
                book = book,
                readingStatus = status,
                isCategorized = isCategorized
            )
        ) {
            target.add(book.id)
            alsoAddTo?.add(book.id)
        }
    }
}

data class CategoryRuleSuggestions(
    val authors: List<String> = emptyList(),
    val subjects: List<String> = emptyList(),
    val series: List<String> = emptyList(),
    val publishers: List<String> = emptyList(),
    val directories: List<String> = emptyList()
) {
    fun forField(field: CategoryRuleField): List<String> = when (field) {
        CategoryRuleField.Author -> authors
        CategoryRuleField.Subject -> subjects
        CategoryRuleField.Series -> series
        CategoryRuleField.Publisher -> publishers
        CategoryRuleField.SourcePath -> directories
        CategoryRuleField.Title,
        CategoryRuleField.Format,
        CategoryRuleField.ImportOrigin,
        CategoryRuleField.ReadingStatus,
        CategoryRuleField.CategoryStatus -> emptyList()
    }

    companion object {
        private const val MAX_SUGGESTIONS_PER_FIELD = 24

        fun fromBooks(
            books: List<Book>,
            aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
            mergeCjkVariants: Boolean = true,
            preferSimplifiedDisplay: Boolean = isDefaultLocaleSimplifiedChinese()
        ): CategoryRuleSuggestions {
            if (books.isEmpty()) return CategoryRuleSuggestions()
            return CategoryRuleSuggestions(
                authors = rankAliasScopedValues(
                    rawValues = books.flatMap { it.authors },
                    scope = GroupAliasScope.Author,
                    aliasIndex = aliasIndex,
                    mergeCjkVariants = mergeCjkVariants,
                    preferSimplifiedDisplay = preferSimplifiedDisplay
                ),
                subjects = rankDistinctValues(
                    rawValues = books.flatMap { it.subjectList },
                    mergeCjkVariants = mergeCjkVariants,
                    preferSimplifiedDisplay = preferSimplifiedDisplay
                ),
                series = rankAliasScopedValues(
                    rawValues = books.mapNotNull { it.series },
                    scope = GroupAliasScope.Series,
                    aliasIndex = aliasIndex,
                    mergeCjkVariants = mergeCjkVariants,
                    preferSimplifiedDisplay = preferSimplifiedDisplay
                ),
                publishers = rankDistinctValues(
                    rawValues = books.mapNotNull { it.publisher },
                    mergeCjkVariants = mergeCjkVariants,
                    preferSimplifiedDisplay = preferSimplifiedDisplay
                ),
                directories = rankDistinctValues(
                    rawValues = books.mapNotNull { it.extractOriginalDirectoryName() },
                    mergeCjkVariants = mergeCjkVariants,
                    preferSimplifiedDisplay = preferSimplifiedDisplay
                )
            )
        }

        private fun rankAliasScopedValues(
            rawValues: List<String>,
            scope: GroupAliasScope,
            aliasIndex: GroupAliasIndex,
            mergeCjkVariants: Boolean,
            preferSimplifiedDisplay: Boolean
        ): List<String> {
            val buckets = LinkedHashMap<String, MutableList<String>>()
            val canonicalOverrides = HashMap<String, String>()
            for (raw in rawValues) {
                val trimmed = raw.trim()
                if (trimmed.isNotEmpty()) {
                    val identity = aliasIndex.resolveGroupIdentity(scope, trimmed, mergeCjkVariants)
                    if (identity.key.isNotEmpty()) {
                        buckets.getOrPut(identity.key) { mutableListOf() }.add(trimmed)
                        identity.canonicalNameOverride?.let { canonicalOverrides.putIfAbsent(identity.key, it) }
                    }
                }
            }
            return buckets.entries
                .sortedWith(compareByDescending<Map.Entry<String, MutableList<String>>> { it.value.size }.thenBy { it.key })
                .take(MAX_SUGGESTIONS_PER_FIELD)
                .map { (key, values) ->
                    canonicalOverrides[key] ?: resolveCanonicalGroupName(
                        rawValues = values,
                        preferSimplifiedScript = preferSimplifiedDisplay
                    )
                }
        }

        private fun rankDistinctValues(
            rawValues: List<String>,
            mergeCjkVariants: Boolean,
            preferSimplifiedDisplay: Boolean
        ): List<String> {
            val buckets = LinkedHashMap<String, MutableList<String>>()
            for (raw in rawValues) {
                val trimmed = raw.trim()
                if (trimmed.isNotEmpty()) {
                    val key = normalizeSearchField(trimmed, mergeCjkVariants)
                    if (key.isNotEmpty()) {
                        buckets.getOrPut(key) { mutableListOf() }.add(trimmed)
                    }
                }
            }
            return buckets.entries
                .sortedWith(compareByDescending<Map.Entry<String, MutableList<String>>> { it.value.size }.thenBy { it.key })
                .take(MAX_SUGGESTIONS_PER_FIELD)
                .map { (_, values) ->
                    resolveCanonicalGroupName(
                        rawValues = values,
                        preferSimplifiedScript = preferSimplifiedDisplay
                    )
                }
        }
    }
}

fun parseFormatRuleValues(raw: String): Set<BookFormat> =
    raw.split(ENUM_VALUE_DELIMITER)
        .mapNotNullTo(LinkedHashSet()) { token -> BookFormat.fromExtension(token.trim()) }

fun parseImportOriginRuleValues(raw: String): Set<BookImportOrigin> =
    raw.split(ENUM_VALUE_DELIMITER)
        .mapNotNullTo(LinkedHashSet()) { token -> BookImportOrigin.fromRuleValue(token) }

fun parseReadingStatusRuleValues(raw: String): Set<BookshelfReadingStatusFilter> =
    raw.split(ENUM_VALUE_DELIMITER)
        .mapNotNullTo(LinkedHashSet()) { token -> BookshelfReadingStatusFilter.fromRuleValue(token) }

private fun parseFormatExtensions(raw: String): Set<String> =
    raw.split(ENUM_VALUE_DELIMITER)
        .mapNotNullTo(LinkedHashSet()) { token ->
            val cleaned = token.trim()
            if (cleaned.isEmpty()) {
                null
            } else {
                BookFormat.fromExtension(cleaned)?.extension ?: cleaned.lowercase(Locale.ROOT)
            }
        }

fun parseBookSubjects(rawSubjects: String?): List<String> {
    if (rawSubjects.isNullOrBlank()) return emptyList()
    return rawSubjects
        .split(SUBJECT_DELIMITER_REGEX)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}

private fun compileRegexOrNull(pattern: String): Regex? {
    return try {
        Regex(pattern, setOf(RegexOption.IGNORE_CASE))
    } catch (_: PatternSyntaxException) {
        null
    }
}
