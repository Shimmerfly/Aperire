package com.dollchestra.aperire.domain.system

import kotlinx.serialization.Serializable

@Serializable
enum class ReaderPreloadScope(val wireValue: String) {
    Off("off"),
    NextOnly("next_only"),
    Standard("standard"),
    Expanded("expanded");

    fun chapterOffsets(): IntArray = when (this) {
        Off -> intArrayOf()
        NextOnly -> intArrayOf(1)
        Standard -> intArrayOf(1, -1, 2)
        Expanded -> intArrayOf(1, -1, 2, 3, -2, 4)
    }

    companion object {
        fun fromWireValue(raw: String?): ReaderPreloadScope =
            entries.firstOrNull {
                it.wireValue.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true)
            } ?: Standard
    }
}

@Serializable
data class ReaderMemoryConfig(
    val enableWebViewPrewarm: Boolean = true,
    val maxCachedChapters: Int = DEFAULT_CACHED_CHAPTERS,
    val preloadScope: ReaderPreloadScope = ReaderPreloadScope.Standard,
    val enablePreparedDom: Boolean = true,
    val enableImagePrewarm: Boolean = true,
    val aggressiveTrim: Boolean = false,
) {
    fun normalized(): ReaderMemoryConfig = copy(
        maxCachedChapters = maxCachedChapters.coerceIn(MIN_CACHED_CHAPTERS, MAX_CACHED_CHAPTERS),
    )

    val maxCacheBytes: Int
        get() {
            val clamped = maxCachedChapters.coerceIn(MIN_CACHED_CHAPTERS, MAX_CACHED_CHAPTERS)
            return if (clamped <= CONSERVATIVE_CACHED_CHAPTERS) {
                CONSERVATIVE_CACHE_BYTES
            } else {
                ((clamped * STANDARD_CACHE_BYTES.toLong()) / DEFAULT_CACHED_CHAPTERS).toInt()
            }
        }

    val maxPreparedSections: Int
        get() = if (enablePreparedDom) DEFAULT_PREPARED_SECTIONS else 0

    val footprintTier: Int
        get() {
            val score = (if (enableWebViewPrewarm) 2 else 0) +
                when {
                    maxCachedChapters <= 4 -> 0
                    maxCachedChapters <= 12 -> 1
                    else -> 2
                } +
                (if (preloadScope == ReaderPreloadScope.Expanded) 1 else 0) +
                (if (enableImagePrewarm) 1 else 0)
            return when {
                score <= 1 -> 1
                score <= 4 -> 2
                else -> 3
            }
        }

    companion object {
        const val MIN_CACHED_CHAPTERS = 1
        const val CONSERVATIVE_CACHED_CHAPTERS = 3
        const val DEFAULT_CACHED_CHAPTERS = 10
        const val PERFORMANCE_CACHED_CHAPTERS = 20
        const val MAX_CACHED_CHAPTERS = 24
        const val DEFAULT_PREPARED_SECTIONS = 2
        private const val CONSERVATIVE_CACHE_BYTES = 512 * 1024
        private const val STANDARD_CACHE_BYTES = 2 * 1024 * 1024

        val CONSERVATIVE = ReaderMemoryConfig(
            enableWebViewPrewarm = false,
            maxCachedChapters = CONSERVATIVE_CACHED_CHAPTERS,
            preloadScope = ReaderPreloadScope.NextOnly,
            enablePreparedDom = false,
            enableImagePrewarm = false,
            aggressiveTrim = true,
        )

        val STANDARD = ReaderMemoryConfig(
            enableWebViewPrewarm = true,
            maxCachedChapters = DEFAULT_CACHED_CHAPTERS,
            preloadScope = ReaderPreloadScope.Standard,
            enablePreparedDom = true,
            enableImagePrewarm = true,
            aggressiveTrim = false,
        )

        val PERFORMANCE = ReaderMemoryConfig(
            enableWebViewPrewarm = true,
            maxCachedChapters = PERFORMANCE_CACHED_CHAPTERS,
            preloadScope = ReaderPreloadScope.Expanded,
            enablePreparedDom = true,
            enableImagePrewarm = true,
            aggressiveTrim = false,
        )
    }
}

enum class ReaderMemoryPolicy(val wireValue: String) {
    Conservative("conservative"),
    Standard("standard"),
    Performance("performance"),
    Custom("custom");

    fun resolveConfig(customConfig: ReaderMemoryConfig = ReaderMemoryConfig.STANDARD): ReaderMemoryConfig = when (this) {
        Conservative -> ReaderMemoryConfig.CONSERVATIVE
        Standard -> ReaderMemoryConfig.STANDARD
        Performance -> ReaderMemoryConfig.PERFORMANCE
        Custom -> customConfig.normalized()
    }

    companion object {
        fun fromWireValue(raw: String?): ReaderMemoryPolicy =
            entries.firstOrNull {
                it.wireValue.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true)
            } ?: Standard
    }
}

data class DeveloperSettings(
    val verboseLoggingEnabled: Boolean = false,
    val webViewDebuggingEnabled: Boolean = false,
    val readerDebugHudEnabled: Boolean = false,
    val showBookParseDiagnostics: Boolean = false,
    val readerMemoryPolicy: ReaderMemoryPolicy = ReaderMemoryPolicy.Standard,
    val customMemoryConfig: ReaderMemoryConfig = ReaderMemoryConfig.STANDARD,
) {
    val effectiveMemoryConfig: ReaderMemoryConfig
        get() = readerMemoryPolicy.resolveConfig(customMemoryConfig)

    companion object {
        val DEFAULT = DeveloperSettings()
    }
}
