package com.dollchestra.aperire.domain.book

import java.util.Locale
import kotlinx.serialization.Serializable

@Serializable
enum class BookCreatorRole(
    val storageKey: String,
    val marcRelator: String,
) {
    Author("author", "aut"),
    Illustrator("illustrator", "ill"),
    Translator("translator", "trl"),
    OriginalAuthor("original_author", "org"),
    Editor("editor", "edt"),
    Supervisor("supervisor", "cns"),
    CharacterDesigner("character_designer", "art");

    val isExtraRole: Boolean
        get() = this != Author && this != Illustrator && this != Translator

    companion object {
        private val byKey: Map<String, BookCreatorRole> = entries.associateBy { it.storageKey }

        fun fromStorageKey(key: String): BookCreatorRole? = byKey[key.trim().lowercase(Locale.ROOT)]
    }
}

@Serializable
data class BookCreator(
    val name: String,
    val role: BookCreatorRole = BookCreatorRole.Author,
)

data class PartitionedCreators(
    val author: String?,
    val illustrator: String?,
    val translator: String?,
    val extraCreators: List<BookCreator>,
)

/**
 * 标准可编辑书目字段清单（核心、扩展角色与出版托管字段，storageKey 用于持久化编辑态与 OPF 精准脏修补）。
 */
enum class BookMetadataField(val storageKey: String) {
    Title("title"),
    Author("author"),
    Description("description"),
    Series("series"),
    SeriesPosition("seriesPosition"),
    Subtitle("subtitle"),
    OriginalTitle("originalTitle"),
    Illustrator("illustrator"),
    Translator("translator"),
    ExtraCreators("extraCreators"),
    Publisher("publisher"),
    PublishDate("publishDate"),
    Isbn("isbn"),
    Language("language"),
    Subjects("subjects"),
    SourceUrl("sourceUrl"),
    Rights("rights"),
    TitleSort("titleSort"),
    AuthorSort("authorSort"),
    PublicationType("publicationType"),
    Extent("extent");

    companion object {
        private val byKey: Map<String, BookMetadataField> = entries.associateBy { it.storageKey }

        fun fromStorageKey(key: String): BookMetadataField? = byKey[key]
    }
}

data class BookMetadataDraft(
    val title: String,
    val author: String? = null,
    val description: String? = null,
    val series: String? = null,
    val seriesPosition: Float? = null,
    val subtitle: String? = null,
    val originalTitle: String? = null,
    val illustrator: String? = null,
    val translator: String? = null,
    val extraCreators: List<BookCreator> = emptyList(),
    val publisher: String? = null,
    val publishDate: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val subjects: String? = null,
    val sourceUrl: String? = null,
    val rights: String? = null,
    val titleSort: String? = null,
    val authorSort: String? = null,
    val publicationType: String? = null,
    val extent: String? = null,
) {
    fun valueFor(field: BookMetadataField): String? =
        FIELD_GETTERS.getValue(field)(this)

    fun withField(field: BookMetadataField, value: String?): BookMetadataDraft {
        val cleaned = value?.trim()?.takeIf { it.isNotEmpty() }
        return FIELD_SETTERS.getValue(field)(this, cleaned)
    }

    companion object {
        private val FIELD_GETTERS: Map<BookMetadataField, (BookMetadataDraft) -> String?> = mapOf(
            BookMetadataField.Title to { it.title },
            BookMetadataField.Author to { it.author },
            BookMetadataField.Description to { it.description },
            BookMetadataField.Series to { it.series },
            BookMetadataField.SeriesPosition to { it.seriesPosition?.let(::formatSeriesPosition) },
            BookMetadataField.Subtitle to { it.subtitle },
            BookMetadataField.OriginalTitle to { it.originalTitle },
            BookMetadataField.Illustrator to { it.illustrator },
            BookMetadataField.Translator to { it.translator },
            BookMetadataField.ExtraCreators to {
                BookMetadataSanitizer.formatExtraCreatorsSummary(it.extraCreators)
            },
            BookMetadataField.Publisher to { it.publisher },
            BookMetadataField.PublishDate to { it.publishDate },
            BookMetadataField.Isbn to { it.isbn },
            BookMetadataField.Language to { it.language },
            BookMetadataField.Subjects to { it.subjects },
            BookMetadataField.SourceUrl to { it.sourceUrl },
            BookMetadataField.Rights to { it.rights },
            BookMetadataField.TitleSort to { it.titleSort },
            BookMetadataField.AuthorSort to { it.authorSort },
            BookMetadataField.PublicationType to { it.publicationType },
            BookMetadataField.Extent to { it.extent },
        )

        private val FIELD_SETTERS: Map<BookMetadataField, (BookMetadataDraft, String?) -> BookMetadataDraft> = mapOf(
            BookMetadataField.Title to { d, v -> d.copy(title = v ?: d.title) },
            BookMetadataField.Author to { d, v -> d.copy(author = v) },
            BookMetadataField.Description to { d, v -> d.copy(description = v) },
            BookMetadataField.Series to { d, v ->
                d.copy(series = v, seriesPosition = if (v == null) null else d.seriesPosition)
            },
            BookMetadataField.SeriesPosition to { d, v ->
                d.copy(seriesPosition = v?.toFloatOrNull()?.takeIf { it >= 0f })
            },
            BookMetadataField.Subtitle to { d, v -> d.copy(subtitle = v) },
            BookMetadataField.OriginalTitle to { d, v -> d.copy(originalTitle = v) },
            BookMetadataField.Illustrator to { d, v -> d.copy(illustrator = v) },
            BookMetadataField.Translator to { d, v -> d.copy(translator = v) },
            BookMetadataField.ExtraCreators to { d, v ->
                d.copy(extraCreators = BookMetadataSanitizer.parseExtraCreatorsSummary(v))
            },
            BookMetadataField.Publisher to { d, v -> d.copy(publisher = v) },
            BookMetadataField.PublishDate to { d, v -> d.copy(publishDate = v) },
            BookMetadataField.Isbn to { d, v -> d.copy(isbn = v) },
            BookMetadataField.Language to { d, v -> d.copy(language = v) },
            BookMetadataField.Subjects to { d, v -> d.copy(subjects = v) },
            BookMetadataField.SourceUrl to { d, v -> d.copy(sourceUrl = v) },
            BookMetadataField.Rights to { d, v -> d.copy(rights = v) },
            BookMetadataField.TitleSort to { d, v -> d.copy(titleSort = v) },
            BookMetadataField.AuthorSort to { d, v -> d.copy(authorSort = v) },
            BookMetadataField.PublicationType to { d, v -> d.copy(publicationType = v) },
            BookMetadataField.Extent to { d, v -> d.copy(extent = v) },
        )

        fun fromBook(book: Book): BookMetadataDraft = BookMetadataDraft(
            title = book.title,
            author = book.author,
            description = book.description,
            series = book.series,
            seriesPosition = book.seriesPosition,
            subtitle = book.subtitle,
            originalTitle = book.originalTitle,
            illustrator = book.illustrator,
            translator = book.translator,
            extraCreators = book.extraCreators,
            publisher = book.publisher,
            publishDate = book.publishDate,
            isbn = book.isbn,
            language = book.language,
            subjects = book.subjects,
            sourceUrl = book.sourceUrl,
            rights = book.rights,
            titleSort = book.titleSort,
            authorSort = book.authorSort,
            publicationType = book.publicationType,
            extent = book.extent,
        )

        fun formatSeriesPosition(position: Float): String {
            val intVal = position.toInt()
            return if (position == intVal.toFloat()) intVal.toString() else position.toString()
        }
    }
}

data class BookExportOptions(
    val injectMetadata: Boolean = false,
    val injectCover: Boolean = false,
    val convertTxtToEpub: Boolean = false,
) {
    val requiresRepackage: Boolean
        get() = injectMetadata || injectCover || convertTxtToEpub

    companion object {
        val ORIGINAL = BookExportOptions()
    }
}

object BookMetadataSanitizer {

    private const val CREATOR_SEPARATOR = " / "
    private const val SUBJECT_SEPARATOR = ", "
    private const val SOURCE_URL_SEPARATOR = "\n"

    private val CREATOR_SPLIT_REGEX = Regex("""\s*(?:/|／|;|；|\r?\n)\s*""")
    private val SUBJECT_SPLIT_REGEX = Regex("""\s*[,，、;；|｜\r?\n]+\s*""")
    private val SOURCE_URL_SPLIT_REGEX = Regex("""\s*[\r\n]+\s*""")
    private val LANG_DELIMITER_REGEX = Regex("""[,，;；/\s]+""")
    private val ISBN_PREFIX_REGEX = Regex("""^(?:urn:)?isbn\s*:?\s*""", RegexOption.IGNORE_CASE)
    private val ISBN_STRIP_REGEX = Regex("""[\s\-]""")
    private val MULTI_SPACE_REGEX = Regex("""[ \t]+""")

    private val NON_LINGUISTIC_LANG_CODES = setOf("und", "zxx", "mis", "mul")
    private val RTL_SCRIPTS = setOf("Arab", "Hebr", "Syrc", "Thaa", "Nkoo", "Adlm", "Mend", "Rohg")
    private val RTL_PRIMARY_LANGUAGES = setOf(
        "ar", "arc", "ckb", "dv", "fa", "he", "ks", "nqo", "ps", "sd", "syr", "ug", "ur", "yi"
    )

    // ISO 639-2/B bibliographic codes & legacy aliases not returned by Locale.getISO3Language()
    private val LEGACY_LANG_ALIASES = mapOf(
        "alb" to "sq",
        "arm" to "hy",
        "baq" to "eu",
        "bur" to "my",
        "chi" to "zh",
        "cze" to "cs",
        "dut" to "nl",
        "fre" to "fr",
        "geo" to "ka",
        "ger" to "de",
        "gre" to "el",
        "ice" to "is",
        "mac" to "mk",
        "mao" to "mi",
        "may" to "ms",
        "per" to "fa",
        "rum" to "ro",
        "slo" to "sk",
        "tib" to "bo",
        "wel" to "cy",
        "jp" to "ja",
        "iw" to "he",
        "in" to "id",
        "ji" to "yi",
        "mo" to "ro",
    )

    private val ISO3_TO_ISO1: Map<String, String> by lazy {
        buildMap(220) {
            for (iso1 in Locale.getISOLanguages()) {
                val canonical = LEGACY_LANG_ALIASES[iso1] ?: iso1
                runCatching { Locale.forLanguageTag(canonical).isO3Language }
                    .getOrNull()
                    ?.takeIf { it.length == 3 }
                    ?.let { putIfAbsent(it.lowercase(Locale.ROOT), canonical) }
            }
            putAll(LEGACY_LANG_ALIASES)
        }
    }

    fun sanitize(draft: BookMetadataDraft): BookMetadataDraft {
        val cleanTitle = cleanSingleLine(draft.title)
            ?: throw IllegalArgumentException("Book title must not be blank")
        val cleanSeries = cleanSingleLine(draft.series)
        val cleanSeriesPosition = if (cleanSeries != null) {
            draft.seriesPosition?.takeIf { it.isFinite() && it >= 0f }
        } else {
            null
        }
        return BookMetadataDraft(
            title = cleanTitle,
            author = normalizeCreatorList(draft.author),
            description = cleanMultiline(draft.description),
            series = cleanSeries,
            seriesPosition = cleanSeriesPosition,
            subtitle = cleanSingleLine(draft.subtitle),
            originalTitle = cleanSingleLine(draft.originalTitle),
            illustrator = normalizeCreatorList(draft.illustrator),
            translator = normalizeCreatorList(draft.translator),
            extraCreators = normalizeExtraCreators(draft.extraCreators),
            publisher = cleanSingleLine(draft.publisher),
            publishDate = cleanSingleLine(draft.publishDate),
            isbn = normalizeIsbn(draft.isbn),
            language = normalizeLanguageTag(draft.language),
            subjects = normalizeSubjectList(draft.subjects),
            sourceUrl = normalizeSourceUrls(draft.sourceUrl),
            rights = cleanMultiline(draft.rights),
            titleSort = cleanSingleLine(draft.titleSort),
            authorSort = cleanSingleLine(draft.authorSort),
            publicationType = cleanSingleLine(draft.publicationType),
            extent = cleanSingleLine(draft.extent),
        )
    }

    fun computeChangedFields(original: Book, sanitized: BookMetadataDraft): Set<BookMetadataField> {
        val before = BookMetadataDraft.fromBook(original)
        val changed = LinkedHashSet<BookMetadataField>()
        for (field in BookMetadataField.entries) {
            when (field) {
                BookMetadataField.SeriesPosition -> {
                    if (before.seriesPosition != sanitized.seriesPosition) {
                        changed.add(field)
                    }
                }
                BookMetadataField.ExtraCreators -> {
                    if (normalizeExtraCreators(before.extraCreators) != normalizeExtraCreators(sanitized.extraCreators)) {
                        changed.add(field)
                    }
                }
                else -> {
                    val prev = normalizeForComparison(field, before.valueFor(field))
                    val next = normalizeForComparison(field, sanitized.valueFor(field))
                    if (prev != next) {
                        changed.add(field)
                    }
                }
            }
        }
        return changed
    }

    fun splitCreators(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(CREATOR_SPLIT_REGEX)
            .mapNotNull(::cleanSingleLine)
            .distinct()
    }

    fun joinCreators(names: Collection<String>): String? {
        val cleaned = names.mapNotNull(::cleanSingleLine).distinct()
        return cleaned.takeIf { it.isNotEmpty() }?.joinToString(CREATOR_SEPARATOR)
    }

    fun normalizeExtraCreators(creators: Collection<BookCreator>): List<BookCreator> {
        val seen = LinkedHashSet<Pair<BookCreatorRole, String>>()
        val result = ArrayList<BookCreator>(creators.size)
        for (creator in creators) {
            val cleanName = if (creator.role.isExtraRole) cleanSingleLine(creator.name) else null
            if (cleanName != null && seen.add(creator.role to cleanName)) {
                result.add(BookCreator(name = cleanName, role = creator.role))
            }
        }
        return result
    }

    fun collectAllCreators(
        author: String?,
        illustrator: String?,
        translator: String?,
        extraCreators: Collection<BookCreator> = emptyList(),
    ): List<BookCreator> = buildList {
        splitCreators(author).forEach { add(BookCreator(name = it, role = BookCreatorRole.Author)) }
        splitCreators(illustrator).forEach { add(BookCreator(name = it, role = BookCreatorRole.Illustrator)) }
        splitCreators(translator).forEach { add(BookCreator(name = it, role = BookCreatorRole.Translator)) }
        addAll(normalizeExtraCreators(extraCreators))
    }

    fun partitionCreators(entries: Collection<BookCreator>): PartitionedCreators {
        val authors = ArrayList<String>()
        val illustrators = ArrayList<String>()
        val translators = ArrayList<String>()
        val extras = ArrayList<BookCreator>()
        for (entry in entries) {
            val names = splitCreators(entry.name)
            for (name in names) {
                when (entry.role) {
                    BookCreatorRole.Author -> authors.add(name)
                    BookCreatorRole.Illustrator -> illustrators.add(name)
                    BookCreatorRole.Translator -> translators.add(name)
                    else -> extras.add(BookCreator(name = name, role = entry.role))
                }
            }
        }
        return PartitionedCreators(
            author = joinCreators(authors),
            illustrator = joinCreators(illustrators),
            translator = joinCreators(translators),
            extraCreators = normalizeExtraCreators(extras),
        )
    }

    fun formatExtraCreatorsSummary(creators: Collection<BookCreator>): String? {
        val cleaned = normalizeExtraCreators(creators)
        return cleaned.takeIf { it.isNotEmpty() }
            ?.joinToString("\n") { "${it.role.storageKey}:${it.name}" }
    }

    fun parseExtraCreatorsSummary(raw: String?): List<BookCreator> {
        if (raw.isNullOrBlank()) return emptyList()
        val parsed = raw.lineSequence().mapNotNull { line ->
            val trimmed = line.trim()
            val sep = trimmed.indexOf(':')
            if (sep <= 0) return@mapNotNull null
            val role = BookCreatorRole.fromStorageKey(trimmed.substring(0, sep)) ?: return@mapNotNull null
            val name = cleanSingleLine(trimmed.substring(sep + 1)) ?: return@mapNotNull null
            BookCreator(name = name, role = role)
        }.toList()
        return normalizeExtraCreators(parsed)
    }

    fun splitSubjects(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(SUBJECT_SPLIT_REGEX)
            .mapNotNull(::cleanSingleLine)
            .distinct()
    }

    fun joinSubjects(tags: Collection<String>): String? {
        val cleaned = tags.mapNotNull(::cleanSingleLine).distinct()
        return cleaned.takeIf { it.isNotEmpty() }?.joinToString(SUBJECT_SEPARATOR)
    }

    fun splitSourceUrls(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(SOURCE_URL_SPLIT_REGEX)
            .mapNotNull(::cleanSingleLine)
            .distinct()
    }

    fun joinSourceUrls(urls: Collection<String>): String? {
        val cleaned = urls.mapNotNull(::cleanSingleLine).distinct()
        return cleaned.takeIf { it.isNotEmpty() }?.joinToString(SOURCE_URL_SEPARATOR)
    }

    fun normalizeIsbn(raw: String?): String? {
        val cleaned = cleanSingleLine(raw)?.replace(ISBN_PREFIX_REGEX, "")?.trim() ?: return null
        return cleaned.takeIf { it.isNotEmpty() }
    }

    fun compactIsbnDigits(raw: String?): String? {
        val normalized = normalizeIsbn(raw) ?: return null
        val compact = normalized.replace(ISBN_STRIP_REGEX, "").uppercase(Locale.ROOT)
        return compact.takeIf { it.isNotEmpty() }
    }

    fun isValidIsbn(raw: String?): Boolean {
        val compact = compactIsbnDigits(raw) ?: return false
        return when (compact.length) {
            10 -> isValidIsbn10(compact)
            13 -> isValidIsbn13(compact)
            else -> false
        }
    }

    fun normalizeLanguageTag(raw: String?): String? {
        val cleaned = cleanSingleLine(raw) ?: return null
        val firstToken = cleaned.split(LANG_DELIMITER_REGEX).firstOrNull { it.isNotBlank() } ?: return null
        val parts = firstToken.replace('_', '-').split('-').filter { it.isNotBlank() }
        if (parts.isEmpty()) return null

        val rawPrimary = parts[0].lowercase(Locale.ROOT)
        val primary = ISO3_TO_ISO1[rawPrimary] ?: rawPrimary
        if (primary in NON_LINGUISTIC_LANG_CODES || !isAsciiLetters(primary) || primary.length !in 2..3) {
            return null
        }
        if (parts.size == 1) return primary

        val normalized = ArrayList<String>(parts.size)
        normalized.add(primary)
        var inExtension = false
        for (i in 1 until parts.size) {
            val sub = parts[i]
            if (sub.length !in 1..8 || !isAsciiAlnum(sub)) return null
            if (inExtension) {
                normalized.add(sub.lowercase(Locale.ROOT))
            } else if (sub.length == 1) {
                inExtension = true
                normalized.add(sub.lowercase(Locale.ROOT))
            } else if (sub.length == 2 && isAsciiLetters(sub)) {
                normalized.add(sub.uppercase(Locale.ROOT))
            } else if (sub.length == 4 && isAsciiLetters(sub)) {
                normalized.add(sub.lowercase(Locale.ROOT).replaceFirstChar { it.uppercaseChar() })
            } else {
                normalized.add(sub.lowercase(Locale.ROOT))
            }
        }
        return normalized.joinToString("-")
    }

    fun isRtlLanguageTag(raw: String?): Boolean {
        val normalized = normalizeLanguageTag(raw) ?: return false
        val parts = normalized.split('-')
        val scriptSubtag = parts.drop(1).firstOrNull { it.length == 4 && isAsciiLetters(it) }
        if (scriptSubtag != null) {
            return scriptSubtag in RTL_SCRIPTS
        }
        return parts[0] in RTL_PRIMARY_LANGUAGES
    }

    private fun isAsciiLetters(value: String): Boolean =
        value.isNotEmpty() && value.all { it in 'a'..'z' || it in 'A'..'Z' }

    private fun isAsciiAlnum(value: String): Boolean =
        value.isNotEmpty() && value.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }

    private fun normalizeCreatorList(raw: String?): String? = joinCreators(splitCreators(raw))

    private fun normalizeSubjectList(raw: String?): String? = joinSubjects(splitSubjects(raw))

    private fun normalizeSourceUrls(raw: String?): String? = joinSourceUrls(splitSourceUrls(raw))

    private fun normalizeForComparison(field: BookMetadataField, value: String?): String? = when (field) {
        BookMetadataField.Description,
        BookMetadataField.Rights -> cleanMultiline(value)
        BookMetadataField.Author,
        BookMetadataField.Illustrator,
        BookMetadataField.Translator -> normalizeCreatorList(value)
        BookMetadataField.Subjects -> normalizeSubjectList(value)
        BookMetadataField.SourceUrl -> normalizeSourceUrls(value)
        BookMetadataField.Isbn -> normalizeIsbn(value)
        BookMetadataField.Language -> normalizeLanguageTag(value)
        else -> cleanSingleLine(value)
    }

    private fun cleanSingleLine(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return raw.replace('\r', ' ')
            .replace('\n', ' ')
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
            .takeIf { it.isNotEmpty() }
    }

    private fun cleanMultiline(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return raw.replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
            .takeIf { it.isNotEmpty() }
    }

    private fun isValidIsbn10(compact: String): Boolean {
        var sum = 0
        for (i in 0 until 10) {
            val ch = compact[i]
            val digit = when {
                ch in '0'..'9' -> ch - '0'
                i == 9 && ch == 'X' -> 10
                else -> return false
            }
            sum += digit * (10 - i)
        }
        return sum % 11 == 0
    }

    private fun isValidIsbn13(compact: String): Boolean {
        if (!compact.startsWith("978") && !compact.startsWith("979")) return false
        var sum = 0
        for (i in 0 until 13) {
            val ch = compact[i]
            if (ch !in '0'..'9') return false
            val digit = ch - '0'
            sum += if (i % 2 == 0) digit else digit * 3
        }
        return sum % 10 == 0
    }
}
