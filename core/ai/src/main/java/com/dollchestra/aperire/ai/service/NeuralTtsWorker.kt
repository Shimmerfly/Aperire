package com.dollchestra.aperire.ai.service

import com.dollchestra.aperire.domain.ai.AiRuntimeStatus
import com.dollchestra.aperire.domain.ai.AiTtsModelManifest
import com.dollchestra.aperire.domain.reader.TtsVoiceInfo
import java.io.File

internal data class SynthesizedPcm16(
    val bytes: ByteArray,
    val sampleRateHz: Int,
    val channelCount: Int = 1,
)

/**
 * `:ai` 进程内的单实例神经 TTS 模型持有者。
 *
 * 串行化模型加载、卸载与原生合成调用，确保切换模型时先释放旧权重，避免双模型常驻触发 LMK。
 */
internal class NeuralTtsWorker(
    private val engineFactory: NeuralTtsEngineFactory = SherpaOnnxTtsEngine.FACTORY,
) {

    private val lock = Any()
    private var loaded: LoadedModel? = null

    fun loadModel(manifest: AiTtsModelManifest, modelDir: File): Boolean = synchronized(lock) {
        val canonicalDir = modelDir.canonicalFile
        val current = loaded
        if (current != null && current.manifest.id == manifest.id && current.modelDir == canonicalDir) {
            return true
        }
        unloadLocked()
        val engine = engineFactory.create(manifest, canonicalDir)
        loaded = LoadedModel(
            manifest = manifest,
            modelDir = canonicalDir,
            engine = engine,
        )
        true
    }

    fun unload() = synchronized(lock) {
        unloadLocked()
    }

    fun listVoices(): List<TtsVoiceInfo> = synchronized(lock) {
        val current = loaded ?: return emptyList()
        current.manifest.resolveVoices(current.engine.numSpeakers)
    }

    fun synthesize(text: String, speakerId: Int, speed: Float): SynthesizedPcm16 = synchronized(lock) {
        val current = loaded ?: throw IllegalStateException("No neural TTS model loaded in :ai runtime")
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return SynthesizedPcm16(
                bytes = ByteArray(0),
                sampleRateHz = current.engine.sampleRateHz.coerceAtLeast(MIN_SAMPLE_RATE_HZ),
            )
        }
        val samples = current.engine.generate(text = trimmed, speakerId = speakerId, speed = speed)
        val pcm16 = Pcm16Converter.floatToPcm16Le(samples)
        val sampleRate = current.engine.sampleRateHz.takeIf { it > 0 } ?: current.manifest.sampleRateHz
        SynthesizedPcm16(
            bytes = pcm16,
            sampleRateHz = sampleRate,
            channelCount = 1,
        )
    }

    fun status(processName: String): AiRuntimeStatus = synchronized(lock) {
        val current = loaded
        AiRuntimeStatus(
            protocolVersion = AiRuntimeStatus.PROTOCOL_VERSION,
            processName = processName,
            ttsReady = current != null,
            embeddingReady = false,
            loadedTtsModelId = current?.manifest?.id.orEmpty(),
            loadedEmbeddingModelId = "",
            loadedTtsSpeakerCount = current?.engine?.numSpeakers ?: 0,
            loadedTtsSampleRateHz = current?.engine?.sampleRateHz ?: 0,
        )
    }

    private fun unloadLocked() {
        val previous = loaded ?: return
        loaded = null
        runCatching { previous.engine.release() }
    }

    private data class LoadedModel(
        val manifest: AiTtsModelManifest,
        val modelDir: File,
        val engine: NeuralTtsEngine,
    )

    companion object {
        private const val MIN_SAMPLE_RATE_HZ = 8_000
    }
}
