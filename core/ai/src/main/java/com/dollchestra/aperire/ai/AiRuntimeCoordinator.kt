package com.dollchestra.aperire.ai

import android.content.Context
import com.dollchestra.aperire.ai.client.AiRuntimeClient
import com.dollchestra.aperire.ai.storage.AiModelStorage
import com.dollchestra.aperire.ai.storage.InstalledTtsModel
import com.dollchestra.aperire.ai.tts.RemoteNeuralTtsSynthesizer
import com.dollchestra.aperire.domain.ai.AiRuntimeStatus
import com.dollchestra.aperire.domain.reader.TtsAudioSynthesizer

/**
 * `:core:ai` 对 `:app` 暴露的统一入口，负责发现本地已安装模型并构建跨进程合成器。
 */
class AiRuntimeCoordinator(
    val modelStorage: AiModelStorage,
    val runtimeClient: AiRuntimeClient,
) {

    constructor(context: Context) : this(
        modelStorage = AiModelStorage(context),
        runtimeClient = AiRuntimeClient(context),
    )

    fun listInstalledTtsModels(): List<InstalledTtsModel> = modelStorage.listInstalledTtsModels()

    fun buildInstalledTtsSynthesizers(): List<TtsAudioSynthesizer> =
        modelStorage.listInstalledTtsModels().map { installed ->
            RemoteNeuralTtsSynthesizer(
                installedModel = installed,
                runtimeClient = runtimeClient,
            )
        }

    suspend fun getRuntimeStatus(): AiRuntimeStatus? = runtimeClient.getStatus()

    fun shutdown() {
        runtimeClient.disconnect()
    }
}
