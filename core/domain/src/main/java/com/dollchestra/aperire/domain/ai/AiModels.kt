package com.dollchestra.aperire.domain.ai

import com.dollchestra.aperire.domain.reader.TtsAudioChunk
import com.dollchestra.aperire.domain.reader.TtsBackendType
import com.dollchestra.aperire.domain.reader.TtsNeuralArchitecture
import com.dollchestra.aperire.domain.reader.TtsVoiceInfo
import kotlinx.serialization.Serializable

@Serializable
enum class AiModelKind {
    Tts,
    Embedding,
}

@Serializable
data class AiRuntimeStatus(
    val protocolVersion: Int = PROTOCOL_VERSION,
    val processName: String = "",
    val ttsReady: Boolean = false,
    val embeddingReady: Boolean = false,
    val loadedTtsModelId: String = "",
    val loadedEmbeddingModelId: String = "",
    val loadedTtsSpeakerCount: Int = 0,
    val loadedTtsSampleRateHz: Int = 0,
) {
    companion object {
        const val PROTOCOL_VERSION = 1
    }
}

@Serializable
data class AiTtsVoiceSpec(
    val speakerId: Int,
    val id: String = speakerId.toString(),
    val displayName: String,
    val localeTag: String = "",
)

/**
 * 端侧离线神经 TTS 模型的磁盘目录布局与运行参数描述（落盘为 `manifest.json`）。
 *
 * 所有相对路径均相对于模型根目录解析，支持 Kokoro / Matcha / VITS / Piper 等 Sherpa-ONNX 架构。
 */
@Serializable
data class AiTtsModelManifest(
    val id: String,
    val displayName: String,
    val architecture: TtsNeuralArchitecture,
    val localeTags: List<String> = emptyList(),
    val sampleRateHz: Int = TtsAudioChunk.DEFAULT_SAMPLE_RATE_HZ,
    val modelFile: String = "",
    val acousticModelFile: String = "",
    val vocoderFile: String = "",
    val voicesFile: String = "",
    val tokensFile: String = "tokens.txt",
    val lexiconFiles: List<String> = emptyList(),
    val dataDir: String = "",
    val dictDir: String = "",
    val ruleFsts: List<String> = emptyList(),
    val ruleFars: List<String> = emptyList(),
    val lang: String = "",
    val noiseScale: Float = DEFAULT_NOISE_SCALE,
    val noiseScaleW: Float = DEFAULT_NOISE_SCALE_W,
    val lengthScale: Float = DEFAULT_LENGTH_SCALE,
    val speakerCount: Int = 1,
    val voices: List<AiTtsVoiceSpec> = emptyList(),
    val sha256: String = "",
) {
    fun resolveVoices(runtimeSpeakerCount: Int = speakerCount): List<TtsVoiceInfo> {
        val defaultLocale = localeTags.firstOrNull().orEmpty()
        if (voices.isNotEmpty()) {
            return voices.map { spec ->
                TtsVoiceInfo(
                    id = spec.speakerId.toString(),
                    name = spec.id.ifBlank { spec.speakerId.toString() },
                    localeTag = spec.localeTag.ifBlank { defaultLocale },
                    displayName = spec.displayName.ifBlank { "$displayName #${spec.speakerId}" },
                    backendType = TtsBackendType.LocalNeural,
                    isNetworkRequired = false,
                )
            }
        }
        val count = runtimeSpeakerCount.coerceAtLeast(1)
        return List(count) { sid ->
            TtsVoiceInfo(
                id = sid.toString(),
                name = "$id#$sid",
                localeTag = defaultLocale,
                displayName = if (count == 1) displayName else "$displayName #${sid + 1}",
                backendType = com.dollchestra.aperire.domain.reader.TtsBackendType.LocalNeural,
                isNetworkRequired = false,
            )
        }
    }

    companion object {
        const val MANIFEST_FILE_NAME = "manifest.json"
        const val DEFAULT_NOISE_SCALE = 0.667f
        const val DEFAULT_NOISE_SCALE_W = 0.8f
        const val DEFAULT_LENGTH_SCALE = 1.0f
    }
}

@Serializable
data class AiEmbeddingModelManifest(
    val id: String,
    val displayName: String,
    val modelFile: String,
    val dimensions: Int,
    val maxContextTokens: Int,
    val localeTags: List<String> = emptyList(),
    val sha256: String = "",
)

/**
 * 端侧或外部语义向量生成契约（预留给后续 llama.cpp GGUF Embedding 及 BYOK 后端接入）。
 */
interface TextEmbeddingEngine {
    val modelId: String
    val dimensions: Int

    suspend fun prepare(): Boolean
    suspend fun embed(text: String): FloatArray
    suspend fun embedBatch(texts: List<String>): List<FloatArray> = texts.map { embed(it) }
    fun release() {}
}
