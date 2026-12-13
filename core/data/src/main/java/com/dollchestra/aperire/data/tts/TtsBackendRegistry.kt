package com.dollchestra.aperire.data.tts

import android.content.Context
import com.dollchestra.aperire.domain.reader.TtsAudioSynthesizer
import com.dollchestra.aperire.domain.reader.TtsBackendCatalog
import com.dollchestra.aperire.domain.reader.TtsEngineInfo
import com.dollchestra.aperire.domain.reader.TtsPlaybackBackend
import java.util.concurrent.ConcurrentHashMap

/**
 * 全局多后端 TTS 目录与路由器。
 *
 * 默认托管 [SystemTtsEngine]，同时为后续接入的自定义 HTTP / OpenAI 兼容源与
 * 端侧离线神经模型（Sherpa-ONNX / Kokoro）提供即插即用的 [registerSynthesizer] 插槽。
 */
class TtsBackendRegistry(
    private val systemEngine: SystemTtsEngine,
    private val audioPlayerFactory: () -> TtsAudioPlayer = { PcmAudioTrackPlayer() }
) : TtsBackendCatalog {

    constructor(context: Context) : this(SystemTtsEngine(context))

    private val customEntries = ConcurrentHashMap<String, RegisteredEntry>()

    fun registerSynthesizer(synthesizer: TtsAudioSynthesizer) {
        val info = synthesizer.engineInfo
        val previous = customEntries.put(
            info.id,
            RegisteredEntry(
                info = info,
                backend = SynthesizerTtsBackend(
                    synthesizer = synthesizer,
                    audioPlayer = audioPlayerFactory()
                )
            )
        )
        previous?.backend?.shutdown()
    }

    fun unregisterSynthesizer(engineId: String) {
        customEntries.remove(engineId)?.backend?.shutdown()
    }

    override fun listEngines(): List<TtsEngineInfo> {
        val customEngines = customEntries.values.map { it.info }
        val systemEngines = systemEngine.listSystemEngines()
        return customEngines + systemEngines
    }

    override fun resolveBackend(engineId: String?): TtsPlaybackBackend {
        val key = engineId?.trim().orEmpty()
        if (key.isNotEmpty()) {
            customEntries[key]?.let { return it.backend }
        }
        return systemEngine
    }

    override fun defaultBackend(): TtsPlaybackBackend = systemEngine

    fun shutdownAll() {
        systemEngine.shutdown()
        customEntries.values.forEach { it.backend.shutdown() }
        customEntries.clear()
    }

    private data class RegisteredEntry(
        val info: TtsEngineInfo,
        val backend: SynthesizerTtsBackend
    )
}
