package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import java.util.UUID
import kotlinx.serialization.Serializable

private const val ALIAS_GROUP_KEY_PREFIX = "alias:"
private const val MAX_ALIAS_SUGGESTIONS = 36

@Serializable
enum class GroupAliasScope {
    Author,
    Series;

    val stripCreatorRoles: Boolean
        get() = this == Author
}

fun BookshelfGroupBy.toAliasScope(): GroupAliasScope? = when (this) {
    BookshelfGroupBy.Author -> GroupAliasScope.Author
    BookshelfGroupBy.Series -> GroupAliasScope.Series
    BookshelfGroupBy.None,
    BookshelfGroupBy.Subject,
    BookshelfGroupBy.Directory,
    BookshelfGroupBy.Origin,
    BookshelfGroupBy.CoverHue -> null
}

fun GroupAliasScope.toGroupBy(): BookshelfGroupBy = when (this) {
    GroupAliasScope.Author -> BookshelfGroupBy.Author
    GroupAliasScope.Series -> BookshelfGroupBy.Series
}

/**
 * 用户自定义分组别名规则（L3）。
 *
 * 非破坏性作用于作者/系列分组与书架双向搜索，不修改单本书籍原始元数据。
 * [id] 为稳定主键，确保重命名 [canonicalName] 时不会打断已展开分组状态。
 */
@Serializable
data class GroupAliasRule(
    val id: String = UUID.randomUUID().toString(),
    val scope: GroupAliasScope,
    val canonicalName: String,
    val aliases: List<String> = emptyList()
) {
    fun normalized(mergeCjkVariants: Boolean = true): GroupAliasRule? {
        val cleanCanonical = sanitizeName(canonicalName)
        if (cleanCanonical.isEmpty()) return null

        val canonicalKey = normalizeBookshelfGroupKey(
            raw = cleanCanonical,
            mergeCjkVariants = mergeCjkVariants,
            stripCreatorRoles = scope.stripCreatorRoles
        )
        val seenKeys = HashSet<String>().apply { add(canonicalKey) }
        val cleanAliases = buildList {
            for (rawAlias in aliases) {
                val clean = sanitizeName(rawAlias)
                if (clean.isEmpty() || clean.equals(cleanCanonical, ignoreCase = true)) continue
                val key = normalizeBookshelfGroupKey(
                    raw = clean,
                    mergeCjkVariants = mergeCjkVariants,
                    stripCreatorRoles = scope.stripCreatorRoles
                )
                if (key.isEmpty()) continue
                if (seenKeys.add(key)) {
                    add(clean)
                }
            }
        }
        if (cleanAliases.isEmpty()) return null

        return copy(
            id = id.ifBlank { UUID.randomUUID().toString() },
            canonicalName = cleanCanonical,
            aliases = cleanAliases
        )
    }

    fun matchesBook(book: Book, mergeCjkVariants: Boolean = true): Boolean {
        val targetKeys = normalizedKeys(mergeCjkVariants)
        if (targetKeys.isEmpty()) return false
        return when (scope) {
            GroupAliasScope.Author -> {
                book.authors.any { name ->
                    val key = normalizeBookshelfGroupKey(name, mergeCjkVariants, stripCreatorRoles = true)
                    key.isNotEmpty() && key in targetKeys
                } || book.author?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
                    val key = normalizeBookshelfGroupKey(raw, mergeCjkVariants, stripCreatorRoles = true)
                    key.isNotEmpty() && key in targetKeys
                } == true
            }
            GroupAliasScope.Series -> {
                val raw = book.series?.trim().orEmpty()
                if (raw.isEmpty()) return false
                val key = normalizeBookshelfGroupKey(raw, mergeCjkVariants, stripCreatorRoles = false)
                key.isNotEmpty() && key in targetKeys
            }
        }
    }

    fun normalizedKeys(mergeCjkVariants: Boolean = true): Set<String> {
        val keys = LinkedHashSet<String>(aliases.size + 1)
        val canonicalKey = normalizeBookshelfGroupKey(
            raw = canonicalName,
            mergeCjkVariants = mergeCjkVariants,
            stripCreatorRoles = scope.stripCreatorRoles
        )
        if (canonicalKey.isNotEmpty()) keys.add(canonicalKey)
        for (alias in aliases) {
            val aliasKey = normalizeBookshelfGroupKey(
                raw = alias,
                mergeCjkVariants = mergeCjkVariants,
                stripCreatorRoles = scope.stripCreatorRoles
            )
            if (aliasKey.isNotEmpty()) keys.add(aliasKey)
        }
        return keys
    }

    companion object {
        fun sanitizeName(raw: String): String =
            raw.replace("\n", "").replace("\r", "").trim()
    }
}

data class ResolvedGroupIdentity(
    val key: String,
    val canonicalNameOverride: String?,
    val matchedRule: GroupAliasRule?
)

/**
 * 预编译的 L1→L2→L3 别名索引，为书架分组、双向检索与搜索联想提供 O(1) 规则查询。
 */
class GroupAliasIndex private constructor(
    private val mergeCjkVariants: Boolean,
    private val authorRulesByKey: Map<String, GroupAliasRule>,
    private val seriesRulesByKey: Map<String, GroupAliasRule>,
    private val searchVariantsByRuleId: Map<String, List<String>>
) {
    val isEmpty: Boolean
        get() = authorRulesByKey.isEmpty() && seriesRulesByKey.isEmpty()

    fun resolveRule(scope: GroupAliasScope, normalizedKey: String): GroupAliasRule? {
        if (normalizedKey.isEmpty()) return null
        val map = when (scope) {
            GroupAliasScope.Author -> authorRulesByKey
            GroupAliasScope.Series -> seriesRulesByKey
        }
        return map[normalizedKey]
    }

    fun resolveGroupIdentity(
        scope: GroupAliasScope,
        raw: String,
        mergeCjkVariants: Boolean = this.mergeCjkVariants
    ): ResolvedGroupIdentity {
        val baseKey = normalizeBookshelfGroupKey(
            raw = raw,
            mergeCjkVariants = mergeCjkVariants,
            stripCreatorRoles = scope.stripCreatorRoles
        )
        if (isEmpty) {
            return ResolvedGroupIdentity(
                key = baseKey,
                canonicalNameOverride = null,
                matchedRule = null
            )
        }
        val rule = resolveRule(scope, baseKey)
        return if (rule != null) {
            ResolvedGroupIdentity(
                key = "$ALIAS_GROUP_KEY_PREFIX${rule.id}",
                canonicalNameOverride = rule.canonicalName,
                matchedRule = rule
            )
        } else {
            ResolvedGroupIdentity(
                key = baseKey,
                canonicalNameOverride = null,
                matchedRule = null
            )
        }
    }

    /**
     * 返回书籍某字段在双向等价检索下的全部规范化检索变体（主名 + 全部别名 + 原值）。
     */
    fun searchVariantsFor(
        scope: GroupAliasScope,
        raw: String,
        mergeCjkVariants: Boolean = this.mergeCjkVariants
    ): List<String> {
        val baseField = normalizeSearchField(raw, mergeCjkVariants)
        if (baseField.isEmpty()) return emptyList()
        if (isEmpty) return listOf(baseField)

        val baseKey = normalizeBookshelfGroupKey(
            raw = raw,
            mergeCjkVariants = mergeCjkVariants,
            stripCreatorRoles = scope.stripCreatorRoles
        )
        val rule = resolveRule(scope, baseKey) ?: return listOf(baseField)
        val variants = searchVariantsByRuleId[rule.id].orEmpty()
        return if (baseField in variants) variants else variants + baseField
    }

    companion object {
        val EMPTY = GroupAliasIndex(
            mergeCjkVariants = true,
            authorRulesByKey = emptyMap(),
            seriesRulesByKey = emptyMap(),
            searchVariantsByRuleId = emptyMap()
        )

        fun build(
            rules: List<GroupAliasRule>,
            mergeCjkVariants: Boolean = true
        ): GroupAliasIndex {
            if (rules.isEmpty()) {
                return GroupAliasIndex(
                    mergeCjkVariants = mergeCjkVariants,
                    authorRulesByKey = emptyMap(),
                    seriesRulesByKey = emptyMap(),
                    searchVariantsByRuleId = emptyMap()
                )
            }

            val authorMap = HashMap<String, GroupAliasRule>()
            val seriesMap = HashMap<String, GroupAliasRule>()
            val searchVariantsMap = HashMap<String, List<String>>(rules.size)

            for (rule in rules) {
                val cleanCanonical = GroupAliasRule.sanitizeName(rule.canonicalName)
                if (cleanCanonical.isEmpty()) continue
                val targetMap = when (rule.scope) {
                    GroupAliasScope.Author -> authorMap
                    GroupAliasScope.Series -> seriesMap
                }
                val keys = rule.normalizedKeys(mergeCjkVariants)
                for (key in keys) {
                    targetMap.putIfAbsent(key, rule)
                }

                val variants = LinkedHashSet<String>()
                normalizeSearchField(cleanCanonical, mergeCjkVariants)
                    .takeIf { it.isNotEmpty() }
                    ?.let(variants::add)
                for (alias in rule.aliases) {
                    normalizeSearchField(alias, mergeCjkVariants)
                        .takeIf { it.isNotEmpty() }
                        ?.let(variants::add)
                }
                if (variants.isNotEmpty()) {
                    searchVariantsMap[rule.id] = variants.toList()
                }
            }

            return GroupAliasIndex(
                mergeCjkVariants = mergeCjkVariants,
                authorRulesByKey = authorMap,
                seriesRulesByKey = seriesMap,
                searchVariantsByRuleId = searchVariantsMap
            )
        }
    }
}

/**
 * 检测候选规则是否与同作用域内其他规则存在归一化键冲突；无冲突返回 `null`。
 */
fun findConflictingGroupAliasRule(
    candidate: GroupAliasRule,
    existingRules: List<GroupAliasRule>,
    mergeCjkVariants: Boolean = true
): GroupAliasRule? {
    val candidateKeys = candidate.normalizedKeys(mergeCjkVariants)
    if (candidateKeys.isEmpty()) return null
    for (existing in existingRules) {
        if (existing.id == candidate.id || existing.scope != candidate.scope) continue
        val existingKeys = existing.normalizedKeys(mergeCjkVariants)
        if (candidateKeys.any { it in existingKeys }) {
            return existing
        }
    }
    return null
}

/**
 * 将书架上选中的多个分组名称合并进 L3 别名规则表。
 *
 * 若其中部分名称已命中既有规则，则自动将既有规则与新选分组吸纳为同一条规则并更新主名，
 * 防止产生悬空或冲突规则。
 */
fun mergeGroupsIntoAliasRules(
    existingRules: List<GroupAliasRule>,
    scope: GroupAliasScope,
    canonicalName: String,
    sourceNames: List<String>,
    mergeCjkVariants: Boolean = true,
    newRuleId: String = UUID.randomUUID().toString()
): List<GroupAliasRule> {
    val cleanCanonical = GroupAliasRule.sanitizeName(canonicalName)
    if (cleanCanonical.isEmpty()) return existingRules

    val cleanSources = sourceNames
        .map(GroupAliasRule::sanitizeName)
        .filter { it.isNotEmpty() }
    if (cleanSources.isEmpty()) return existingRules

    val index = GroupAliasIndex.build(existingRules, mergeCjkVariants)
    val matchedRuleIds = LinkedHashSet<String>()
    val lookupNames = listOf(cleanCanonical) + cleanSources
    for (name in lookupNames) {
        val key = normalizeBookshelfGroupKey(
            raw = name,
            mergeCjkVariants = mergeCjkVariants,
            stripCreatorRoles = scope.stripCreatorRoles
        )
        index.resolveRule(scope, key)?.let { matchedRuleIds.add(it.id) }
    }

    val matchedRules = existingRules.filter { it.id in matchedRuleIds }
    val rawAliasPool = buildList {
        for (rule in matchedRules) {
            add(rule.canonicalName)
            addAll(rule.aliases)
        }
        addAll(cleanSources)
    }

    val targetRuleId = matchedRules.firstOrNull()?.id ?: newRuleId
    val mergedRule = GroupAliasRule(
        id = targetRuleId,
        scope = scope,
        canonicalName = cleanCanonical,
        aliases = rawAliasPool
    ).normalized(mergeCjkVariants) ?: return existingRules

    if (matchedRules.isEmpty()) {
        return existingRules + mergedRule
    }

    var inserted = false
    return buildList(existingRules.size - matchedRules.size + 1) {
        for (existing in existingRules) {
            if (existing.id in matchedRuleIds) {
                if (!inserted) {
                    add(mergedRule)
                    inserted = true
                }
            } else {
                add(existing)
            }
        }
    }
}

/**
 * 分组别名合并后迁移受影响的置顶分组键：若任一被合并来源处于置顶状态，则承继到合并后的规范分组键。
 */
fun migratePinnedGroupsForAliasMerge(
    pinnedGroups: Set<BookshelfPinnedGroup>,
    previousRules: List<GroupAliasRule>,
    updatedRules: List<GroupAliasRule>,
    scope: GroupAliasScope,
    canonicalName: String,
    sourceNames: List<String>,
    mergeCjkVariants: Boolean = true
): Set<BookshelfPinnedGroup> {
    if (pinnedGroups.isEmpty()) return pinnedGroups
    val cleanCanonical = GroupAliasRule.sanitizeName(canonicalName)
    if (cleanCanonical.isEmpty()) return pinnedGroups

    val groupType = scope.toGroupBy()
    val previousIndex = GroupAliasIndex.build(previousRules, mergeCjkVariants)
    val updatedIndex = GroupAliasIndex.build(updatedRules, mergeCjkVariants)
    val mergedKey = updatedIndex.resolveGroupIdentity(scope, cleanCanonical, mergeCjkVariants).key
    if (mergedKey.isEmpty()) return pinnedGroups

    val affectedOldKeys = LinkedHashSet<String>()
    for (name in listOf(cleanCanonical) + sourceNames) {
        val clean = GroupAliasRule.sanitizeName(name)
        if (clean.isEmpty()) continue
        val oldKey = previousIndex.resolveGroupIdentity(scope, clean, mergeCjkVariants).key
        if (oldKey.isNotEmpty()) affectedOldKeys.add(oldKey)
    }
    if (affectedOldKeys.isEmpty()) return pinnedGroups

    var anyAffectedPinned = false
    val result = LinkedHashSet<BookshelfPinnedGroup>(pinnedGroups.size + 1)
    for (pinned in pinnedGroups) {
        if (pinned.type == groupType && pinned.key in affectedOldKeys) {
            anyAffectedPinned = true
        } else {
            result.add(pinned)
        }
    }
    if (!anyAffectedPinned) return pinnedGroups

    result.add(BookshelfPinnedGroup(groupType, mergedKey))
    return result
}

/**
 * 统计规则在当前书库中命中的书籍数量。
 */
fun countBooksMatchingAliasRule(
    rule: GroupAliasRule,
    books: List<Book>,
    mergeCjkVariants: Boolean = true
): Int {
    if (books.isEmpty()) return 0
    val keys = rule.normalizedKeys(mergeCjkVariants)
    if (keys.isEmpty()) return 0
    return books.count { book -> rule.matchesBook(book, mergeCjkVariants) }
}

/**
 * 从当前书库提取候选作者/系列名称（按书籍数降序，自动排除已被其他规则占用的键）。
 */
fun extractGroupAliasSuggestions(
    books: List<Book>,
    scope: GroupAliasScope,
    existingRules: List<GroupAliasRule>,
    editingRuleId: String? = null,
    mergeCjkVariants: Boolean = true,
    preferSimplifiedDisplay: Boolean = isDefaultLocaleSimplifiedChinese(),
    limit: Int = MAX_ALIAS_SUGGESTIONS
): List<String> {
    if (books.isEmpty() || limit <= 0) return emptyList()

    val occupiedKeys = HashSet<String>()
    for (rule in existingRules) {
        if (rule.scope != scope || rule.id == editingRuleId) continue
        occupiedKeys.addAll(rule.normalizedKeys(mergeCjkVariants))
    }

    val buckets = LinkedHashMap<String, MutableList<String>>()
    for (book in books) {
        val rawValues = when (scope) {
            GroupAliasScope.Author -> book.authors
            GroupAliasScope.Series -> listOfNotNull(book.series?.trim()?.takeIf { it.isNotEmpty() })
        }
        if (rawValues.isEmpty()) continue
        val seenInBook = HashSet<String>(rawValues.size)
        for (raw in rawValues) {
            val key = normalizeBookshelfGroupKey(
                raw = raw,
                mergeCjkVariants = mergeCjkVariants,
                stripCreatorRoles = scope.stripCreatorRoles
            )
            if (key.isEmpty() || key in occupiedKeys || !seenInBook.add(key)) continue
            buckets.getOrPut(key) { mutableListOf() }.add(raw)
        }
    }

    return buckets.entries
        .sortedWith(compareByDescending<Map.Entry<String, MutableList<String>>> { it.value.size }.thenBy { it.key })
        .take(limit)
        .map { (_, values) ->
            resolveCanonicalGroupName(values, preferSimplifiedScript = preferSimplifiedDisplay)
        }
}
