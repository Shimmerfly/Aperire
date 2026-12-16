package com.dollchestra.aperire.ai.tts

import android.os.DeadObjectException
import com.dollchestra.aperire.ai.client.AiRuntimeClient
import com.dollchestra.aperire.ai.storage.InstalledTtsModel
import com.dollchestra.aperire.domain.reader.TtsAudioChunk
import com.dollchestra.aperire.domain.reader.TtsAudioSynthesizer
import com.dollchestra.aperire.domain.reader.TtsBackendCapabilities
import com.dollchestra.aperire.domain.reader.TtsBackendType
import com.dollchestra.aperire.domain.reader.TtsEngineInfo
import com.dollchestra.aperire.domain.reader.TtsSynthesisRequest
import com.dollchestra.aperire.domain.reader.TtsVoiceInfo

/**
 * 将运行在独立 `:ai` 进程中的 Sherpa-ONNX 模型桥接为 Aperire 标准 [TtsAudioSynthesizer]。
 */
class RemoteNeuralTtsSynthesizer(
    private val installedModel: InstalledTtsModel,
    private val runtimeClient: AiRuntimeClient,
) : TtsAudioSynthesizer {

    override val engineInfo: TtsEngineInfo = TtsEngineInfo(
        id = "$ENGINE_ID_PREFIX${installedModel.manifest.id}",
        label = installedModel.manifest.displayName,
        backendType = TtsBackendType.LocalNeural,
        capabilities = TtsBackendCapabilities.LOCAL_NEURAL_DEFAULT,
    )

    @Volatile
    private var cachedVoices: List<TtsVoiceInfo> = installedModel.manifest.resolveVoices()

    override suspend fun prepare(): Boolean {
        val loaded = runtimeClient.loadTtsModel(
            manifest = installedModel.manifest,
            modelDir = installedModel.directory,
        )
        if (!loaded) return false
        val runtimeVoices = runtimeClient.listTtsVoices()
        if (runtimeVoices.isNotEmpty()) {
            cachedVoices = runtimeVoices
        }
        return true
    }

    override fun listVoices(): List<TtsVoiceInfo> = cachedVoices

    override suspend fun synthesize(request: TtsSynthesisRequest): TtsAudioChunk {
        val speakerId = request.voiceId.toIntOrNull()?.coerceAtLeast(0) ?: 0
        return try {
            runtimeClient.synthesizeTts(
                text = request.text,
                speakerId = speakerId,
                speed = request.speechRate,
            )
        } catch (e: DeadObjectException) {
            if (!prepare()) throw e
            runtimeClient.synthesizeTts(
                text = request.text,
                speakerId = speakerId,
                speed = request.speechRate,
            )
        } catch (e: IllegalStateException) {
            // Handle case where :ai process restarted cleanly and lost its in-memory model state.
            if (!prepare()) throw e
            runtimeClient.synthesizeTts(
                text = request.text,
                speakerId = speakerId,
                speed = request.speechRate,
            )
        }
    }

    override fun release() {
        runtimeClient.unloadTtsModelAsync()
    }

    companion object {
        const val ENGINE_ID_PREFIX = "neural:"
    }
}
