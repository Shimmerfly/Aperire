package com.dollchestra.aperire.ai

import android.content.Context
import com.dollchestra.aperire.data.tts.TtsBackendRegistry
import com.dollchestra.aperire.domain.ai.AiRuntimeStatus

object AiRuntimeBridge {

    const val isAiRuntimeAvailable: Boolean = false

    fun registerInstalledTtsModels(context: Context, registry: TtsBackendRegistry) = Unit

    fun syncInstalledTtsModels(context: Context) = Unit

    @Suppress("FunctionOnlyReturningConstant")
    suspend fun getRuntimeStatus(context: Context): AiRuntimeStatus? = null
}
