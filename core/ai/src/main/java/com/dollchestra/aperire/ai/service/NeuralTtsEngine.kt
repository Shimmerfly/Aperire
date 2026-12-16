package com.dollchestra.aperire.ai.service

import com.dollchestra.aperire.domain.ai.AiTtsModelManifest
import com.k2fsa.sherpa.onnx.OfflineTts
import java.io.File

internal interface NeuralTtsEngine {
    val sampleRateHz: Int
    val numSpeakers: Int

    fun generate(text: String, speakerId: Int, speed: Float): FloatArray
    fun release()
}

internal fun interface NeuralTtsEngineFactory {
    fun create(manifest: AiTtsModelManifest, modelDir: File): NeuralTtsEngine
}

internal class SherpaOnnxTtsEngine(
    private val tts: OfflineTts,
) : NeuralTtsEngine {

    override val sampleRateHz: Int
        get() = tts.sampleRate()

    override val numSpeakers: Int
        get() = tts.numSpeakers()

    override fun generate(text: String, speakerId: Int, speed: Float): FloatArray {
        val clampedSid = speakerId.coerceIn(0, (numSpeakers - 1).coerceAtLeast(0))
        val clampedSpeed = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        return tts.generate(text = text, sid = clampedSid, speed = clampedSpeed).samples
    }

    override fun release() {
        tts.free()
    }

    companion object {
        private const val MIN_SPEED = 0.5f
        private const val MAX_SPEED = 3.0f

        val FACTORY: NeuralTtsEngineFactory = NeuralTtsEngineFactory { manifest, modelDir ->
            val config = SherpaTtsConfigBuilder.build(manifest = manifest, modelDir = modelDir)
            SherpaOnnxTtsEngine(OfflineTts(assetManager = null, config = config))
        }
    }
}
