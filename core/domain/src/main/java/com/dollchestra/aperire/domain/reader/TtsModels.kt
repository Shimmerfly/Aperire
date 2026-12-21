package com.dollchestra.aperire.domain.reader

import kotlinx.serialization.Serializable

/**
 * 语音合成后端类型：系统原生 TTS、自定义 HTTP / OpenAI 兼容接口、端侧离线神经模型（如 Sherpa-ONNX / Kokoro）。
 */
@Serializable
enum class TtsBackendType {
    System,
    HttpApi,
    LocalNeural
}

/**
 * 各后端能力边界声明，用于上层自适应切句长度、预入队与暂停策略。
 */
data class TtsBackendCapabilities(
    val supportsPitch: Boolean = true,
    val supportsPreloadQueue: Boolean = true,
    val supportsTruePause: Boolean = false,
    val supportsWordBoundary: Boolean = false,
    val isOffline: Boolean = true,
    val preferredMaxSegmentChars: Int = TtsSegmentSplitter.DEFAULT_MAX_SEGMENT_CHARS
) {
    companion object {
        val SYSTEM_DEFAULT = TtsBackendCapabilities(
            supportsPitch = true,
            supportsPreloadQueue = true,
            supportsTruePause = false,
            supportsWordBoundary = true,
            isOffline = true,
            preferredMaxSegmentChars = TtsSegmentSplitter.DEFAULT_MAX_SEGMENT_CHARS
        )

        val HTTP_API_DEFAULT = TtsBackendCapabilities(
            supportsPitch = false,
            supportsPreloadQueue = true,
            supportsTruePause = true,
            supportsWordBoundary = false,
            isOffline = false,
            preferredMaxSegmentChars = TtsSegmentSplitter.NEURAL_MAX_SEGMENT_CHARS
        )

        val LOCAL_NEURAL_DEFAULT = TtsBackendCapabilities(
            supportsPitch = false,
            supportsPreloadQueue = true,
            supportsTruePause = true,
            supportsWordBoundary = false,
            isOffline = true,
            preferredMaxSegmentChars = TtsSegmentSplitter.NEURAL_MAX_SEGMENT_CHARS
        )
    }
}

/**
 * 单个朗读语句切片。
 *
 * [blockIndex] 与 [startOffset]/[endOffset] 严格对齐 Web Reader 块归一化文本，
 * [spokenText] 为经过 [TtsTextPreprocessor] 预处理后送往合成引擎的文本，两者解耦以确保高亮永不漂移。
 */
data class TtsSegment(
    val id: String,
    val chapterIndex: Int,
    val blockIndex: Int,
    val startOffset: Int,
    val endOffset: Int,
    val text: String,
    val spokenText: String = text
)

/**
 * 文本朗读预处理契约（预留用于发音替换词典、符号净化与 Ruby 注音过滤）。
 */
fun interface TtsTextPreprocessor {
    fun preprocess(rawText: String): String

    companion object {
        val IDENTITY = TtsTextPreprocessor { it }
    }
}

data class TtsEngineInfo(
    val id: String,
    val label: String,
    val backendType: TtsBackendType = TtsBackendType.System,
    val capabilities: TtsBackendCapabilities = TtsBackendCapabilities.SYSTEM_DEFAULT
)

@Serializable
data class TtsVoiceInfo(
    val id: String,
    val name: String,
    val localeTag: String,
    val displayName: String,
    val backendType: TtsBackendType = TtsBackendType.System,
    val isNetworkRequired: Boolean = false
)

enum class TtsPlaybackStatus {
    Idle,
    Preparing,
    Playing,
    Paused,
    Error
}

enum class TtsErrorReason {
    EngineInitFailed,
    NoReadableContent,
    SynthesisFailed
}

data class TtsHighlightTarget(
    val chapterIndex: Int,
    val blockIndex: Int,
    val startOffset: Int,
    val endOffset: Int
)

/**
 * 全局朗读播放状态的单一真源（SSOT）。
 *
 * 高频每秒跳动的定时关闭剩余秒数由控制器单独通过 `StateFlow<Int>` 暴露，避免引发阅读页与前台通知的每秒全量刷新。
 */
data class TtsPlaybackState(
    val bookId: Long? = null,
    val bookTitle: String = "",
    val bookCoverPath: String? = null,
    val chapterIndex: Int = 0,
    val chapterTitle: String = "",
    val status: TtsPlaybackStatus = TtsPlaybackStatus.Idle,
    val errorReason: TtsErrorReason? = null,
    val segments: List<TtsSegment> = emptyList(),
    val currentSegmentIndex: Int = 0,
    val speechRate: Float = ReadingSettings.DEFAULT_TTS_SPEECH_RATE,
    val pitch: Float = ReadingSettings.DEFAULT_TTS_PITCH,
    val autoFollow: Boolean = true,
    val stopOnExitReader: Boolean = false,
    val sleepTimerMinutes: Int = 0,
    val activeEngineId: String = "",
    val activeVoiceId: String = "",
    val availableEngines: List<TtsEngineInfo> = emptyList(),
    val availableVoices: List<TtsVoiceInfo> = emptyList()
) {
    val isActive: Boolean
        get() = status == TtsPlaybackStatus.Preparing ||
            status == TtsPlaybackStatus.Playing ||
            status == TtsPlaybackStatus.Paused

    val isPlaying: Boolean
        get() = status == TtsPlaybackStatus.Playing

    val currentSegment: TtsSegment?
        get() = segments.getOrNull(currentSegmentIndex)

    fun highlightTargetFor(targetBookId: Long?): TtsHighlightTarget? {
        if (!isActive || targetBookId == null || bookId != targetBookId) return null
        val segment = currentSegment ?: return null
        return TtsHighlightTarget(
            chapterIndex = segment.chapterIndex,
            blockIndex = segment.blockIndex,
            startOffset = segment.startOffset,
            endOffset = segment.endOffset
        )
    }

    companion object {
        val IDLE = TtsPlaybackState()
    }
}

interface TtsBackendListener {
    fun onStart(utteranceId: String)
    fun onDone(utteranceId: String)
    fun onError(utteranceId: String)
    fun onRangeStart(utteranceId: String, start: Int, end: Int) {}
}

/**
 * 控制器面对的统一朗读后端契约，屏蔽系统直通播音引擎与预合成音频流管线差异。
 */
interface TtsPlaybackBackend {
    val backendType: TtsBackendType
    val capabilities: TtsBackendCapabilities

    suspend fun initialize(engineId: String? = null): Boolean
    fun speak(utteranceId: String, text: String, speechRate: Float, pitch: Float): Boolean
    fun enqueue(utteranceId: String, text: String, speechRate: Float, pitch: Float): Boolean = false
    fun pause(): Boolean = false
    fun resume(): Boolean = false
    fun stop()
    fun shutdown()
    fun listVoices(): List<TtsVoiceInfo>
    fun selectVoice(voiceId: String): Boolean
    fun activeEngineId(): String
    fun activeVoiceId(): String
    fun setListener(listener: TtsBackendListener?)
}

/**
 * 多后端注册与路由目录契约，统一发现系统引擎、自定义 HTTP 配置与端侧离线神经模型。
 */
interface TtsBackendCatalog {
    fun listEngines(): List<TtsEngineInfo>
    fun resolveBackend(engineId: String?): TtsPlaybackBackend
    fun defaultBackend(): TtsPlaybackBackend
}

/**
 * 音频流合成契约（纯合成 SPI）：供自定义 HTTP / OpenAI 兼容接口与端侧 Sherpa-ONNX / Kokoro 模型实现。
 * 播放调度、滑动窗口预取、LRU 缓存与原地暂停/恢复由共享驱动层统一托管。
 */
interface TtsAudioSynthesizer {
    val engineInfo: TtsEngineInfo
    suspend fun prepare(): Boolean = true
    fun listVoices(): List<TtsVoiceInfo>
    suspend fun synthesize(request: TtsSynthesisRequest): TtsAudioChunk
    fun release() {}
}

data class TtsSynthesisRequest(
    val text: String,
    val voiceId: String,
    val speechRate: Float,
    val pitch: Float
)

enum class TtsAudioFormat {
    Pcm16,
    Wav,
    Mp3,
    Opus
}

data class TtsWordBoundary(
    val startChar: Int,
    val endChar: Int,
    val offsetMs: Long
)

data class TtsAudioChunk(
    val bytes: ByteArray,
    val format: TtsAudioFormat,
    val sampleRateHz: Int = DEFAULT_SAMPLE_RATE_HZ,
    val channelCount: Int = 1,
    val wordBoundaries: List<TtsWordBoundary> = emptyList()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TtsAudioChunk) return false
        return format == other.format &&
            sampleRateHz == other.sampleRateHz &&
            channelCount == other.channelCount &&
            wordBoundaries == other.wordBoundaries &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + format.hashCode()
        result = 31 * result + sampleRateHz
        result = 31 * result + channelCount
        result = 31 * result + wordBoundaries.hashCode()
        return result
    }

    companion object {
        const val DEFAULT_SAMPLE_RATE_HZ = 24_000
    }
}

@Serializable
enum class TtsHttpProtocol {
    OpenAiCompatible,
    CustomTemplate
}

/**
 * 自定义 HTTP / OpenAI 兼容 TTS 源配置契约（apiKey 仅保存密文引用键，不直接明文落盘）。
 */
@Serializable
data class TtsHttpConfig(
    val id: String,
    val displayName: String,
    val protocol: TtsHttpProtocol = TtsHttpProtocol.OpenAiCompatible,
    val endpointUrl: String,
    val model: String = "",
    val defaultVoice: String = "",
    val apiKeyRef: String = "",
    val headers: Map<String, String> = emptyMap(),
    val bodyTemplate: String = "",
    val audioFormat: String = "wav",
    val maxSegmentChars: Int = TtsSegmentSplitter.NEURAL_MAX_SEGMENT_CHARS
)

@Serializable
enum class TtsNeuralArchitecture {
    Kokoro,
    Matcha,
    Vits,
    Piper
}

/**
 * 端侧离线神经 TTS 模型元数据契约（按需下载至应用私有存储并进行 SHA-256 校验）。
 */
@Serializable
data class TtsNeuralModelSpec(
    val id: String,
    val displayName: String,
    val architecture: TtsNeuralArchitecture,
    val localeTags: List<String>,
    val sampleRateHz: Int = TtsAudioChunk.DEFAULT_SAMPLE_RATE_HZ,
    val modelDirectoryPath: String = "",
    val sha256: String = "",
    val speakerCount: Int = 1
)

/**
 * 纯 Kotlin 句级文本切分器。
 *
 * 输出切片坐标基于与 Web Reader `buildBlockTextModel` 一致的空白归一化文本，
 * 保证 Native 朗读进度与 WebView 句级高亮严格对齐。
 */
object TtsSegmentSplitter {

    const val DEFAULT_MAX_SEGMENT_CHARS = 180
    const val NEURAL_MAX_SEGMENT_CHARS = 320
    const val MAX_SEGMENT_CHARS = DEFAULT_MAX_SEGMENT_CHARS
    private const val SOFT_SPLIT_MIN_CHARS = 50
    private const val MIN_SEGMENT_CHARS = 40

    private val HARD_TERMINATORS = charArrayOf('。', '！', '？', '!', '?', '；', ';', '…')
    private val SOFT_DELIMITERS = charArrayOf('，', ',', '、', '：', ':', '—', '–')
    private val TRAILING_CLOSERS = charArrayOf(
        '”', '’', '」', '』', '）', '》', '】', '〉', '〕', '〗',
        '"', '\'', ')', ']', '}'
    )

    fun normalizeBlockText(raw: String): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length)
        var pendingSpace = false
        for (ch in raw) {
            if (ch.isWhitespace()) {
                if (sb.isNotEmpty()) {
                    pendingSpace = true
                }
            } else {
                if (pendingSpace) {
                    sb.append(' ')
                    pendingSpace = false
                }
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun splitChapterBlocks(
        chapterIndex: Int,
        blocks: List<String>,
        maxSegmentChars: Int = DEFAULT_MAX_SEGMENT_CHARS,
        preprocessor: TtsTextPreprocessor = TtsTextPreprocessor.IDENTITY
    ): List<TtsSegment> {
        if (blocks.isEmpty()) return emptyList()
        val effectiveMax = maxSegmentChars.coerceAtLeast(MIN_SEGMENT_CHARS)
        val result = ArrayList<TtsSegment>(blocks.size * 2)
        for (blockIndex in blocks.indices) {
            val normalized = normalizeBlockText(blocks[blockIndex])
            if (normalized.isEmpty()) continue
            splitNormalizedBlock(
                chapterIndex = chapterIndex,
                blockIndex = blockIndex,
                normalized = normalized,
                maxSegmentChars = effectiveMax,
                preprocessor = preprocessor,
                out = result
            )
        }
        return result
    }

    fun findStartSegmentIndex(
        segments: List<TtsSegment>,
        startBlockIndex: Int,
        startCharOffset: Int = 0
    ): Int {
        if (segments.isEmpty()) return 0
        if (startBlockIndex <= 0 && startCharOffset <= 0) return 0
        val idx = segments.indexOfFirst { seg ->
            seg.blockIndex > startBlockIndex ||
                (seg.blockIndex == startBlockIndex && seg.endOffset > startCharOffset)
        }
        return if (idx >= 0) idx else segments.lastIndex
    }

    private fun splitNormalizedBlock(
        chapterIndex: Int,
        blockIndex: Int,
        normalized: String,
        maxSegmentChars: Int,
        preprocessor: TtsTextPreprocessor,
        out: MutableList<TtsSegment>
    ) {
        val len = normalized.length
        var segStart = 0
        var segmentInBlock = 0

        fun emitSlice(rawStart: Int, rawEnd: Int) {
            var start = rawStart
            var end = rawEnd
            while (start < end && normalized[start].isWhitespace()) start++
            while (end > start && normalized[end - 1].isWhitespace()) end--
            if (start >= end) return
            val slice = normalized.substring(start, end)
            val spoken = preprocessor.preprocess(slice).trim()
            if (!hasSpeakableContent(spoken)) return
            out.add(
                TtsSegment(
                    id = "$chapterIndex:$blockIndex:$segmentInBlock",
                    chapterIndex = chapterIndex,
                    blockIndex = blockIndex,
                    startOffset = start,
                    endOffset = end,
                    text = slice,
                    spokenText = spoken
                )
            )
            segmentInBlock++
        }

        fun emitLongRange(rangeStart: Int, rangeEnd: Int) {
            var cursor = rangeStart
            val softMin = SOFT_SPLIT_MIN_CHARS.coerceAtMost(maxSegmentChars / 2)
            while (rangeEnd - cursor > maxSegmentChars) {
                val windowEnd = cursor + maxSegmentChars
                var splitAt = -1
                for (i in windowEnd - 1 downTo cursor + softMin) {
                    if (normalized[i] in SOFT_DELIMITERS) {
                        splitAt = advancePastClosers(normalized, i + 1, rangeEnd)
                        break
                    }
                }
                if (splitAt <= cursor) {
                    for (i in windowEnd - 1 downTo cursor + softMin) {
                        if (normalized[i] == ' ') {
                            splitAt = i + 1
                            break
                        }
                    }
                }
                if (splitAt <= cursor) {
                    splitAt = windowEnd
                }
                emitSlice(cursor, splitAt)
                cursor = splitAt
            }
            if (cursor < rangeEnd) {
                emitSlice(cursor, rangeEnd)
            }
        }

        var i = 0
        while (i < len) {
            val ch = normalized[i]
            val isSentenceEnd = ch in HARD_TERMINATORS ||
                (ch == '.' && isLatinSentencePeriod(normalized, i))
            if (isSentenceEnd) {
                var end = i + 1
                while (end < len && (normalized[end] in HARD_TERMINATORS || normalized[end] == '.')) {
                    end++
                }
                end = advancePastClosers(normalized, end, len)
                emitLongRange(segStart, end)
                segStart = end
                i = end
            } else {
                i++
            }
        }
        if (segStart < len) {
            emitLongRange(segStart, len)
        }
    }

    private fun isLatinSentencePeriod(text: String, index: Int): Boolean {
        val nextIndex = index + 1
        if (nextIndex >= text.length) {
            return index > 0 && !text[index - 1].isDigit()
        }
        val next = text[nextIndex]
        if (next.isDigit()) return false
        return next.isWhitespace() || next in TRAILING_CLOSERS
    }

    private fun advancePastClosers(text: String, start: Int, limit: Int): Int {
        var pos = start
        while (pos < limit && text[pos] in TRAILING_CLOSERS) {
            pos++
        }
        return pos
    }

    private fun hasSpeakableContent(text: String): Boolean {
        for (ch in text) {
            if (ch.isLetterOrDigit()) return true
        }
        return false
    }
}
