package com.dollchestra.aperire.data.parser.epub

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

internal enum class CreatorRole {
    AUTHOR,
    ILLUSTRATOR,
    TRANSLATOR,
    EDITOR,
    OTHER_NON_AUTHOR
}

internal data class ExtractedCreators(
    val author: String?,
    val illustrator: String?,
    val translator: String?,
    val fileAsAuthor: String? = null,
    val authors: List<String> = emptyList(),
    val illustrators: List<String> = emptyList(),
    val translators: List<String> = emptyList(),
)

internal object EpubCreatorExtractor {

    private const val CREATOR_JOIN_SEPARATOR = " / "

    private val CREATOR_GROUP_DELIMITER_REGEX = Regex("""\s*(?:/|／|;|；)\s*""")
    private val CREATOR_ITEM_DELIMITER_REGEX = Regex("""\s*(?:、|\s+&\s+|\s+＆\s+|\s+and\s+|\s+with\s+)\s*""")
    private val COMMA_DELIMITER_REGEX = Regex("""\s*,\s*""")

    private val BRACKETED_ROLE_PREFIX_REGEX = Regex(
        """^(?:\[|\(|【|（|〔|〈|《)\s*([^\]\)】）〕〉》]+?)\s*(?:\]|\)|】|）|〕|〉|》)\s*[:：\-—/]?\s*(.+)$"""
    )
    private val UNBRACKETED_ROLE_PREFIX_REGEX = Regex("""^([^:：\-—]+?)\s*[:：]\s*(.+)$""")
    private val SPACE_ROLE_PREFIX_REGEX = Regex("""^([^\s:：]+)\s+([^\s].+)$""")
    private val BRACKETED_ROLE_SUFFIX_REGEX = Regex(
        """^(.+?)\s*(?:\[|\(|【|（|〔|〈|《)\s*([^\]\)】）〕〉》]+?)\s*(?:\]|\)|】|）|〕|〉|》)\s*$"""
    )
    private val UNBRACKETED_ROLE_SUFFIX_REGEX = Regex("""^(.+?)\s+([^\s]+)\s*$""")

    private val NATIONALITY_PREFIX_REGEX = Regex(
        """^(?:\[|\(|【|（|〔|〈|《)\s*([日美英法中德俄意瑞韩台港澳清明宋唐汉晋魏朝]|[A-Za-z]{2,3}|""" +
            """日本|美国|英国|法国|德国|俄罗斯|韩国|苏联|中国|古希腊|古罗马)\s*""" +
            """(?:\]|\)|】|）|〕|〉|》)\s*[:：\-—]?\s*(.+)$"""
    )
    private val NATIONALITY_SUFFIX_REGEX = Regex(
        """^(.+?)\s*(?:\[|\(|【|（|〔|〈|《)\s*([日美英法中德俄意瑞韩台港澳清明宋唐汉晋魏朝]|[A-Za-z]{2,3}|""" +
            """日本|美国|英国|法国|德国|俄罗斯|韩国|苏联|中国|古希腊|古罗马)\s*""" +
            """(?:\]|\)|】|）|〕|〉|》)$"""
    )

    private val CALIBRE_LINK_MAP_KEY_REGEX = Regex(""""([^"\\]*(?:\\.[^"\\]*)*)"\s*:""")
    private val CJK_CHARACTER_REGEX = Regex("""[\u4e00-\u9fa5\u3040-\u30ff]""")
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val LEADING_TRAILING_PUNCTUATION_REGEX = Regex("""^[\s,，、/／;；:：\-—_]+|[\s,，、/／;；:：\-—_]+$""")

    private val UNAMBIGUOUS_CJK_PREFIXES = setOf(
        "著", "著者", "作者", "原作", "原案", "企画原案", "原著", "作画", "漫画", "插画", "插图",
        "绘", "画", "絵", "挿絵", "イラスト", "装丁", "装幀", "ブックデザイン",
        "角色原案", "人物原案", "キャラクター原案", "キャラ原案", "キャラクターデザイン",
        "翻译", "译者", "译", "訳", "翻訳", "訳者",
        "编者", "主编", "校对", "录入", "整理", "监修", "編集", "編者", "校正", "監修"
    )

    private val UNAMBIGUOUS_SUFFIXES = UNAMBIGUOUS_CJK_PREFIXES + setOf("文", "装帧", "装画", "编", "编辑")

    private val ROLE_KEYWORD_MAP: Map<String, CreatorRole> = buildMap {
        fun register(role: CreatorRole, vararg keys: String) {
            for (k in keys) put(k, role)
        }
        register(
            CreatorRole.AUTHOR,
            "aut", "author", "writer", "cre", "cmp", "lyr", "wat", "wpr",
            "著", "著者", "作者", "文", "原作", "原著", "原案", "企画原案", "作", "脚本", "シナリオ", "撰", "撰者", "著述",
            "story", "text", "novel", "novel by", "written by", "words by", "original story"
        )
        register(
            CreatorRole.ILLUSTRATOR,
            "ill", "art", "artist", "illustrator", "illustration", "illustrations", "illustrated by",
            "clr", "colorist", "cov", "cover", "cover art", "cover artist", "cover designer",
            "插画", "插图", "绘", "画", "絵", "作画", "漫画", "イラスト", "イラストレーター", "挿絵",
            "装帧", "装画", "装丁", "装幀", "ブックデザイン", "book design",
            "角色原案", "人物原案", "キャラクター原案", "キャラ原案", "キャラクターデザイン",
            "图", "绘图", "插绘", "美工", "drawings", "art by"
        )
        register(
            CreatorRole.TRANSLATOR,
            "trl", "trans", "translator", "translation", "translated by",
            "翻译", "译者", "译", "訳", "翻訳", "訳者", "译作", "翻"
        )
        register(
            CreatorRole.EDITOR,
            "edt", "editor", "edc", "pbd", "edited by", "com", "compiler",
            "编者", "主编", "编", "编辑", "校对", "整理", "录入", "监修", "总编", "选编", "编撰", "编集", "校订", "校勘",
            "編集", "編者", "校正", "監修"
        )
        register(
            CreatorRole.OTHER_NON_AUTHOR,
            "aft", "aui", "pbl", "pub", "publisher", "bkp", "ctg", "dsr", "mrk", "prt", "ann", "cmm", "pfr", "prg",
            "出版社", "出版", "后记", "解说", "序言", "序", "跋", "制作", "排版", "出品", "策划", "发行"
        )
    }

    private data class CreatorCandidate(
        val name: String,
        val role: CreatorRole,
        val displaySeq: Int,
        val fileAs: String? = null
    )

    fun extractCreators(
        creators: List<Element>,
        contributors: List<Element>,
        metas: List<Element> = emptyList(),
        refiningMetas: Map<String, Map<String, String>> = emptyMap()
    ): ExtractedCreators {
        val candidates = ArrayList<CreatorCandidate>(creators.size + contributors.size)
        val effectiveRefining = if (refiningMetas.isNotEmpty()) refiningMetas else extractRefiningMetas(metas)

        creators.forEachIndexed { index, el ->
            parseCreatorElement(el, CreatorRole.AUTHOR, index, effectiveRefining, candidates)
        }
        contributors.forEachIndexed { index, el ->
            parseCreatorElement(el, CreatorRole.OTHER_NON_AUTHOR, 1000 + index, effectiveRefining, candidates)
        }
        // 同时兼容 EPUB 3 <meta property="dcterms:creator|dcterms:contributor">
        var metaCreatorIdx = creators.size
        var metaContribIdx = contributors.size
        for (meta in metas) {
            val prop = meta.attr("property")
            when {
                prop.equals("dcterms:creator", ignoreCase = true) && meta !in creators -> {
                    parseCreatorElement(meta, CreatorRole.AUTHOR, metaCreatorIdx++, effectiveRefining, candidates)
                }
                prop.equals("dcterms:contributor", ignoreCase = true) && meta !in contributors -> {
                    parseCreatorElement(meta, CreatorRole.OTHER_NON_AUTHOR, 1000 + metaContribIdx++, effectiveRefining, candidates)
                }
            }
        }

        if (candidates.none { it.role == CreatorRole.ILLUSTRATOR }) {
            metas.firstOrNull { it.attr("name").equals("calibre:illustrator", ignoreCase = true) }
                ?.attr("content")?.let(::cleanText)
                ?.let { candidates.add(CreatorCandidate(it, CreatorRole.ILLUSTRATOR, 2000)) }
        }

        if (candidates.none { it.role == CreatorRole.AUTHOR }) {
            metas.firstOrNull { it.attr("name").equals("calibre:author_link_map", ignoreCase = true) }
                ?.attr("content")?.let(::extractCalibreAuthors)
                ?.forEachIndexed { index, authorName ->
                    candidates.add(CreatorCandidate(authorName, CreatorRole.AUTHOR, 3000 + index))
                }
        }

        candidates.sortBy { it.displaySeq }

        val authorList = collectRoleNames(candidates, CreatorRole.AUTHOR)
        val illustratorList = collectRoleNames(candidates, CreatorRole.ILLUSTRATOR)
        val translatorList = collectRoleNames(candidates, CreatorRole.TRANSLATOR)
        val authors = authorList.takeIf { it.isNotEmpty() }?.joinToString(CREATOR_JOIN_SEPARATOR)
        val illustrators = illustratorList.takeIf { it.isNotEmpty() }?.joinToString(CREATOR_JOIN_SEPARATOR)
        val translators = translatorList.takeIf { it.isNotEmpty() }?.joinToString(CREATOR_JOIN_SEPARATOR)
        val fileAsAuthor = candidates.asSequence()
            .filter { it.role == CreatorRole.AUTHOR }
            .mapNotNull { it.fileAs?.let(::cleanText) }
            .distinct()
            .joinToString(CREATOR_JOIN_SEPARATOR)
            .ifEmpty { null }
            ?: metas.firstOrNull { it.attr("name").equals("calibre:author_sort", ignoreCase = true) }
                ?.attr("content")?.let(::cleanText)

        return ExtractedCreators(
            author = authors,
            illustrator = illustrators,
            translator = translators,
            fileAsAuthor = fileAsAuthor,
            authors = authorList,
            illustrators = illustratorList,
            translators = translatorList,
        )
    }

    fun extractCreators(
        metadataEl: Element?,
        metas: List<Element> = emptyList(),
        refiningMetas: Map<String, Map<String, String>> = emptyMap()
    ): ExtractedCreators {
        val actualMetas = if (metas.isNotEmpty()) metas else metadataEl?.select("*|meta").orEmpty()
        val actualRefining = if (refiningMetas.isNotEmpty()) refiningMetas else extractRefiningMetas(actualMetas)
        val creators = metadataEl?.select("*|creator").orEmpty()
        val contributors = metadataEl?.select("*|contributor").orEmpty()
        return extractCreators(creators, contributors, actualMetas, actualRefining)
    }

    fun extractCreators(doc: Document): ExtractedCreators {
        val metadataEl = doc.selectFirst("*|package > *|metadata, *|metadata")
        return extractCreators(metadataEl)
    }

    fun extractRefiningMetas(metas: List<Element>): Map<String, Map<String, String>> {
        val refiningMetas = HashMap<String, MutableMap<String, String>>()
        for (meta in metas) {
            val refines = meta.attr("refines").trim().removePrefix("#")
            val prop = meta.attr("property").trim().lowercase()
            if (refines.isNotEmpty() && prop.isNotEmpty()) {
                refiningMetas.getOrPut(refines) { HashMap() }[prop] = meta.text().trim()
            }
        }
        return refiningMetas
    }

    fun mapRoleKeyword(raw: String): CreatorRole? = ROLE_KEYWORD_MAP[raw.trim().lowercase()]

    private fun collectRoleNames(sortedCandidates: List<CreatorCandidate>, role: CreatorRole): List<String> {
        val seen = LinkedHashSet<String>()
        for (c in sortedCandidates) {
            if (c.role == role) seen.add(c.name)
        }
        return if (seen.isEmpty()) emptyList() else seen.toList()
    }

    private fun parseCreatorElement(
        element: Element,
        defaultRole: CreatorRole,
        elementIndex: Int,
        refiningMetas: Map<String, Map<String, String>>,
        out: MutableList<CreatorCandidate>
    ) {
        val rawText = cleanText(element.text()) ?: return
        val id = element.attr("id").trim()
        val refines = if (id.isNotEmpty()) refiningMetas[id] else null
        val baseDisplaySeq = refines?.get("display-seq")?.toIntOrNull() ?: (elementIndex * 10)

        val refinedRoleStr = refines?.get("role")
        val attrRoleStr = element.attrByLocalName("role").ifEmpty { null }
        val idHintRoleStr = inferRoleFromElementId(id)
        val elementResolvedRole = (refinedRoleStr ?: attrRoleStr ?: idHintRoleStr)?.let(::mapRoleKeyword)
        val fileAs = refines?.get("file-as") ?: element.attrByLocalName("file-as").ifEmpty { null }

        val groups = rawText.split(CREATOR_GROUP_DELIMITER_REGEX).filter { it.isNotBlank() }
        for ((groupIndex, groupText) in groups.withIndex()) {
            val (groupTextWithoutPrefix, groupPrefixRole) = stripPrefixRole(groupText)
            val subItems = splitSubItems(groupTextWithoutPrefix, fileAs)
            for ((itemIndex, itemText) in subItems.withIndex()) {
                val (cleanName, inStringRole) = stripRoles(itemText)
                val sanitizedName = stripNationalityQualifier(cleanName)
                if (sanitizedName.isBlank()) continue
                val finalRole = inStringRole ?: groupPrefixRole ?: elementResolvedRole ?: defaultRole
                out.add(CreatorCandidate(sanitizedName, finalRole, baseDisplaySeq + groupIndex * 2 + itemIndex, fileAs))
            }
        }
    }

    private fun inferRoleFromElementId(id: String): String? {
        if (id.isEmpty()) return null
        val idLower = id.lowercase()
        return when {
            idLower.contains("ill") || idLower.contains("art") -> "ill"
            idLower.contains("trl") || idLower.contains("trans") -> "trl"
            idLower.contains("edt") -> "edt"
            idLower.contains("aut") -> "aut"
            else -> null
        }
    }

    private fun splitSubItems(text: String, fileAs: String?): List<String> {
        val primaryItems = text.split(CREATOR_ITEM_DELIMITER_REGEX).filter { it.isNotBlank() }
        val finalItems = ArrayList<String>(primaryItems.size)
        for (item in primaryItems) {
            finalItems.addAll(splitCommaDelimitedNames(item, fileAs))
        }
        return finalItems
    }

    private fun splitCommaDelimitedNames(text: String, fileAs: String?): List<String> {
        if (!text.contains(',')) return listOf(text)
        val parts = text.split(COMMA_DELIMITER_REGEX).filter { it.isNotBlank() }
        if (parts.size <= 1) return listOf(text)
        if (parts.size > 2) return parts

        val p0 = parts[0].trim()
        val p1 = parts[1].trim()
        if (hasRoleDecoration(p0) || hasRoleDecoration(p1)) return parts
        if (CJK_CHARACTER_REGEX.containsMatchIn(p0) || CJK_CHARACTER_REGEX.containsMatchIn(p1)) return parts
        if (fileAs != null && fileAs.equals(text, ignoreCase = true)) return listOf(text)
        if (p0.contains(' ') && p1.contains(' ')) return parts
        return listOf(text)
    }

    private fun hasRoleDecoration(text: String): Boolean {
        val (afterPrefix, prefixRole) = stripPrefixRole(text)
        return prefixRole != null || stripSuffixRole(afterPrefix).second != null
    }

    private fun stripRoles(text: String): Pair<String, CreatorRole?> {
        val (afterPrefix, prefixRole) = stripPrefixRole(text)
        val (cleanName, suffixRole) = stripSuffixRole(afterPrefix)
        return (cleanText(cleanName) ?: "") to (suffixRole ?: prefixRole)
    }

    private fun stripPrefixRole(text: String): Pair<String, CreatorRole?> {
        val trimmed = text.trim()
        BRACKETED_ROLE_PREFIX_REGEX.find(trimmed)?.let { m ->
            val role = mapRoleKeyword(m.groupValues[1])
            val rem = m.groupValues[2].trim()
            if (role != null && rem.isNotEmpty()) return rem to role
        }
        UNBRACKETED_ROLE_PREFIX_REGEX.find(trimmed)?.let { m ->
            val role = mapRoleKeyword(m.groupValues[1])
            val rem = m.groupValues[2].trim()
            if (role != null && rem.isNotEmpty()) return rem to role
        }
        SPACE_ROLE_PREFIX_REGEX.find(trimmed)?.let { m ->
            val firstWord = m.groupValues[1].trim()
            val rem = m.groupValues[2].trim()
            if (firstWord in UNAMBIGUOUS_CJK_PREFIXES && rem.isNotEmpty()) {
                mapRoleKeyword(firstWord)?.let { return rem to it }
            }
        }
        return trimmed to null
    }

    private fun stripSuffixRole(text: String): Pair<String, CreatorRole?> {
        val trimmed = text.trim()
        BRACKETED_ROLE_SUFFIX_REGEX.find(trimmed)?.let { m ->
            val name = m.groupValues[1].trim()
            val role = mapRoleKeyword(m.groupValues[2])
            if (role != null && name.isNotEmpty()) return name to role
        }
        UNBRACKETED_ROLE_SUFFIX_REGEX.find(trimmed)?.let { m ->
            val name = m.groupValues[1].trim()
            val roleWord = m.groupValues[2].trim()
            if (roleWord.lowercase() in UNAMBIGUOUS_SUFFIXES && name.isNotEmpty()) {
                mapRoleKeyword(roleWord)?.let { return name to it }
            }
        }
        return trimmed to null
    }

    private fun stripNationalityQualifier(text: String): String {
        var current = text.trim()
        NATIONALITY_PREFIX_REGEX.find(current)?.let { current = it.groupValues[2].trim() }
        NATIONALITY_SUFFIX_REGEX.find(current)?.let { current = it.groupValues[1].trim() }
        return cleanText(current) ?: ""
    }

    private fun extractCalibreAuthors(jsonContent: String): List<String> = buildList {
        for (match in CALIBRE_LINK_MAP_KEY_REGEX.findAll(jsonContent)) {
            val key = match.groupValues[1].replace("""\"""", "\"").replace("""\\""", "\\").trim()
            cleanText(key)?.let(::add)
        }
    }

    private fun cleanText(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val unescaped = if (text.contains('&')) Parser.unescapeEntities(text, false) else text
        val withoutTags = if (unescaped.contains('<')) HTML_TAG_REGEX.replace(unescaped, "") else unescaped
        val singleSpaced = WHITESPACE_REGEX.replace(withoutTags, " ").trim()
        return LEADING_TRAILING_PUNCTUATION_REGEX.replace(singleSpaced, "").trim().ifEmpty { null }
    }
}
