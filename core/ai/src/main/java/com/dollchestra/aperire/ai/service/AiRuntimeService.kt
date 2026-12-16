package com.dollchestra.aperire.ai.service

import android.app.Application
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log
import com.dollchestra.aperire.ai.ipc.AiAudioTransferResult
import com.dollchestra.aperire.ai.ipc.IAiRuntimeService
import com.dollchestra.aperire.domain.ai.AiRuntimeStatus
import com.dollchestra.aperire.domain.ai.AiTtsModelManifest
import com.dollchestra.aperire.domain.reader.TtsVoiceInfo
import java.io.File
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * 运行在独立 `:ai` 进程中的端侧 AI 运行时宿主服务。
 *
 * 当前托管 Sherpa-ONNX 离线神经 TTS 合成，并预留 llama.cpp Embedding IPC 槽位；
 * 所有绑定客户端断开时自动释放原生模型权重以归还 Native Heap。
 */
class AiRuntimeService : Service() {

    private val worker = NeuralTtsWorker()

    private val binder = object : IAiRuntimeService.Stub() {
        override fun getProtocolVersion(): Int = AiRuntimeStatus.PROTOCOL_VERSION

        override fun getStatusJson(): String {
            val status = worker.status(processName = currentProcessName())
            return json.encodeToString(AiRuntimeStatus.serializer(), status)
        }

        override fun loadTtsModel(manifestJson: String?, modelDirPath: String?): Boolean {
            if (manifestJson.isNullOrBlank() || modelDirPath.isNullOrBlank()) return false
            return runCatching {
                val manifest = json.decodeFromString(AiTtsModelManifest.serializer(), manifestJson)
                worker.loadModel(manifest = manifest, modelDir = File(modelDirPath))
            }.onFailure { t ->
                Log.w(TAG, "Failed to load neural TTS model from $modelDirPath", t)
            }.getOrDefault(false)
        }

        override fun unloadTtsModel() {
            worker.unload()
        }

        override fun listTtsVoicesJson(): String {
            val voices = worker.listVoices()
            return json.encodeToString(ListSerializer(TtsVoiceInfo.serializer()), voices)
        }

        override fun synthesizeTts(text: String?, speakerId: Int, speed: Float): AiAudioTransferResult {
            return runCatching {
                val pcm = worker.synthesize(
                    text = text.orEmpty(),
                    speakerId = speakerId,
                    speed = speed,
                )
                AiAudioTransferResult.fromPcm16(
                    bytes = pcm.bytes,
                    sampleRateHz = pcm.sampleRateHz,
                    channelCount = pcm.channelCount,
                )
            }.getOrElse { t ->
                Log.w(TAG, "Neural TTS synthesis failed", t)
                AiAudioTransferResult.failure(t.message ?: t.javaClass.simpleName)
            }
        }

        override fun loadEmbeddingModel(manifestJson: String?, modelDirPath: String?): Boolean {
            Log.w(TAG, "Embedding runtime is not yet enabled in :ai process")
            return false
        }

        override fun unloadEmbeddingModel() = Unit

        override fun embedText(text: String?): FloatArray {
            throw UnsupportedOperationException("Embedding runtime is not yet enabled in :ai process")
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onUnbind(intent: Intent?): Boolean {
        worker.unload()
        return false
    }

    override fun onDestroy() {
        worker.unload()
        super.onDestroy()
    }

    private fun currentProcessName(): String =
        runCatching { Application.getProcessName() }.getOrDefault("")

    companion object {
        private const val TAG = "AiRuntimeService"

        internal val json: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
