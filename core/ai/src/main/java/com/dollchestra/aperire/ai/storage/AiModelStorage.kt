package com.dollchestra.aperire.ai.storage

import android.content.Context
import android.util.Log
import com.dollchestra.aperire.domain.ai.AiTtsModelManifest
import java.io.File
import kotlinx.serialization.json.Json

data class InstalledTtsModel(
    val manifest: AiTtsModelManifest,
    val directory: File,
)

/**
 * 管理应用私有沙箱内（`filesDir/ai/models/`）的端侧 AI 模型目录与 `manifest.json`。
 */
class AiModelStorage(
    private val modelsRootDir: File,
) {

    constructor(context: Context) : this(File(context.applicationContext.filesDir, MODELS_RELATIVE_ROOT))

    val ttsRootDir: File
        get() = File(modelsRootDir, TTS_SUBDIR)

    val embeddingRootDir: File
        get() = File(modelsRootDir, EMBEDDING_SUBDIR)

    fun ttsModelDir(modelId: String): File {
        val sanitized = sanitizeModelId(modelId)
        return File(ttsRootDir, sanitized)
    }

    fun listInstalledTtsModels(): List<InstalledTtsModel> {
        val root = ttsRootDir
        if (!root.isDirectory) return emptyList()
        return root.listFiles()
            ?.filter { it.isDirectory }
            ?.sortedBy { it.name }
            ?.mapNotNull(::readInstalledModel)
            .orEmpty()
    }

    private fun readInstalledModel(dir: File): InstalledTtsModel? {
        val manifestFile = File(dir, AiTtsModelManifest.MANIFEST_FILE_NAME)
        if (!manifestFile.isFile) return null
        val manifest = runCatching {
            json.decodeFromString(AiTtsModelManifest.serializer(), manifestFile.readText())
        }.onFailure { t ->
            Log.w(TAG, "Skipping invalid TTS manifest in ${dir.name}", t)
        }.getOrNull() ?: return null
        return if (manifest.id.isBlank()) null else InstalledTtsModel(manifest = manifest, directory = dir)
    }

    fun writeTtsManifest(manifest: AiTtsModelManifest): File {
        val dir = ttsModelDir(manifest.id)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        val target = File(dir, AiTtsModelManifest.MANIFEST_FILE_NAME)
        val tmp = File(dir, "${AiTtsModelManifest.MANIFEST_FILE_NAME}.tmp")
        tmp.writeText(json.encodeToString(AiTtsModelManifest.serializer(), manifest))
        if (!tmp.renameTo(target)) {
            target.writeText(tmp.readText())
            tmp.delete()
        }
        return target
    }

    fun deleteTtsModel(modelId: String): Boolean {
        val dir = ttsModelDir(modelId)
        return if (dir.exists()) dir.deleteRecursively() else false
    }

    private fun sanitizeModelId(modelId: String): String {
        val trimmed = modelId.trim()
        require(trimmed.isNotEmpty()) { "Model ID must not be blank" }
        require(!trimmed.contains("..") && !trimmed.contains('/') && !trimmed.contains('\\')) {
            "Invalid model ID: $modelId"
        }
        return trimmed
    }

    companion object {
        private const val TAG = "AiModelStorage"
        private const val MODELS_RELATIVE_ROOT = "ai/models"
        private const val TTS_SUBDIR = "tts"
        private const val EMBEDDING_SUBDIR = "embedding"

        private val json = Json {
            ignoreUnknownKeys = true
            prettyPrint = true
            encodeDefaults = true
        }
    }
}
