package com.dollchestra.aperire.ai

import android.content.Context
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.tts.TtsBackendRegistry
import com.dollchestra.aperire.domain.ai.AiRuntimeStatus

object AiRuntimeBridge {

    const val isAiRuntimeAvailable: Boolean = true

    private val lock = Any()

    @Volatile
    private var coordinatorInstance: AiRuntimeCoordinator? = null
    private val registeredTtsEngineIds = LinkedHashSet<String>()

    fun coordinator(context: Context): AiRuntimeCoordinator {
        return coordinatorInstance ?: synchronized(lock) {
            coordinatorInstance ?: AiRuntimeCoordinator(context.applicationContext).also {
                coordinatorInstance = it
            }
        }
    }

    fun registerInstalledTtsModels(context: Context, registry: TtsBackendRegistry) {
        val synthesizers = coordinator(context).buildInstalledTtsSynthesizers()
        val nextIds = synthesizers.map { it.engineInfo.id }.toSet()
        synchronized(lock) {
            val removedIds = registeredTtsEngineIds - nextIds
            for (removedId in removedIds) {
                registry.unregisterSynthesizer(removedId)
            }
            for (synthesizer in synthesizers) {
                registry.registerSynthesizer(synthesizer)
            }
            registeredTtsEngineIds.clear()
            registeredTtsEngineIds.addAll(nextIds)
        }
    }

    fun syncInstalledTtsModels(context: Context) {
        val appContext = context.applicationContext
        registerInstalledTtsModels(appContext, AppDataRegistry.ttsBackendRegistry(appContext))
    }

    suspend fun getRuntimeStatus(context: Context): AiRuntimeStatus? =
        coordinator(context).getRuntimeStatus()
}
