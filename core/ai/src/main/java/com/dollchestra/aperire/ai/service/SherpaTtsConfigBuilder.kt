package com.dollchestra.aperire.ai.service

import com.dollchestra.aperire.domain.ai.AiTtsModelManifest
import com.dollchestra.aperire.domain.reader.TtsNeuralArchitecture
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsMatchaModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File

internal object SherpaTtsConfigBuilder {

    private const val MIN_THREADS = 2
    private const val MAX_THREADS = 4
    private const val DEFAULT_MAX_SENTENCES = 1

    fun build(
        manifest: AiTtsModelManifest,
        modelDir: File,
        numThreads: Int = defaultThreadCount(),
    ): OfflineTtsConfig {
        require(modelDir.isDirectory) { "TTS model directory does not exist: ${modelDir.absolutePath}" }
        val tokensPath = requireExistingFile(modelDir, manifest.tokensFile, "tokensFile")
        val lexiconPaths = joinResolvedPaths(modelDir, manifest.lexiconFiles, mustExist = true)
        val dataDirPath = resolveOptionalDirectory(modelDir, manifest.dataDir)
        val dictDirPath = resolveOptionalDirectory(modelDir, manifest.dictDir)
        val ruleFsts = joinResolvedPaths(modelDir, manifest.ruleFsts, mustExist = true)
        val ruleFars = joinResolvedPaths(modelDir, manifest.ruleFars, mustExist = true)

        val modelConfig = when (manifest.architecture) {
            TtsNeuralArchitecture.Kokoro -> {
                val modelPath = requireExistingFile(modelDir, manifest.modelFile, "modelFile")
                val voicesPath = requireExistingFile(modelDir, manifest.voicesFile, "voicesFile")
                OfflineTtsModelConfig(
                    kokoro = OfflineTtsKokoroModelConfig(
                        model = modelPath,
                        voices = voicesPath,
                        tokens = tokensPath,
                        dataDir = dataDirPath,
                        lexicon = lexiconPaths,
                        lang = manifest.lang,
                        dictDir = dictDirPath,
                        lengthScale = manifest.lengthScale,
                    ),
                    numThreads = numThreads.coerceAtLeast(1),
                    debug = false,
                    provider = "cpu",
                )
            }
            TtsNeuralArchitecture.Matcha -> {
                val acousticPath = requireExistingFile(modelDir, manifest.acousticModelFile, "acousticModelFile")
                val vocoderPath = requireExistingFile(modelDir, manifest.vocoderFile, "vocoderFile")
                OfflineTtsModelConfig(
                    matcha = OfflineTtsMatchaModelConfig(
                        acousticModel = acousticPath,
                        vocoder = vocoderPath,
                        lexicon = lexiconPaths,
                        tokens = tokensPath,
                        dataDir = dataDirPath,
                        dictDir = dictDirPath,
                        noiseScale = manifest.noiseScale,
                        lengthScale = manifest.lengthScale,
                    ),
                    numThreads = numThreads.coerceAtLeast(1),
                    debug = false,
                    provider = "cpu",
                )
            }
            TtsNeuralArchitecture.Vits,
            TtsNeuralArchitecture.Piper -> {
                val modelPath = requireExistingFile(modelDir, manifest.modelFile, "modelFile")
                OfflineTtsModelConfig(
                    vits = OfflineTtsVitsModelConfig(
                        model = modelPath,
                        lexicon = lexiconPaths,
                        tokens = tokensPath,
                        dataDir = dataDirPath,
                        dictDir = dictDirPath,
                        noiseScale = manifest.noiseScale,
                        noiseScaleW = manifest.noiseScaleW,
                        lengthScale = manifest.lengthScale,
                    ),
                    numThreads = numThreads.coerceAtLeast(1),
                    debug = false,
                    provider = "cpu",
                )
            }
        }

        return OfflineTtsConfig(
            model = modelConfig,
            ruleFsts = ruleFsts,
            ruleFars = ruleFars,
            maxNumSentences = DEFAULT_MAX_SENTENCES,
        )
    }

    fun defaultThreadCount(): Int =
        (Runtime.getRuntime().availableProcessors() / 2).coerceIn(MIN_THREADS, MAX_THREADS)

    private fun resolvePath(modelDir: File, entry: String): File {
        val candidate = File(entry)
        return if (candidate.isAbsolute) candidate else File(modelDir, entry)
    }

    private fun requireExistingFile(modelDir: File, relativeOrAbsolute: String, fieldName: String): String {
        val trimmed = relativeOrAbsolute.trim()
        require(trimmed.isNotEmpty()) { "Missing required TTS manifest field: $fieldName" }
        val file = resolvePath(modelDir, trimmed)
        require(file.isFile) { "Required TTS file ($fieldName) not found: ${file.absolutePath}" }
        return file.absolutePath
    }

    private fun resolveOptionalDirectory(modelDir: File, relativeOrAbsolute: String): String {
        val trimmed = relativeOrAbsolute.trim()
        if (trimmed.isEmpty()) return ""
        val dir = resolvePath(modelDir, trimmed)
        require(dir.isDirectory) { "Required TTS directory not found: ${dir.absolutePath}" }
        return dir.absolutePath
    }

    private fun joinResolvedPaths(modelDir: File, entries: List<String>, mustExist: Boolean): String {
        if (entries.isEmpty()) return ""
        return entries
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(",") { entry ->
                val file = resolvePath(modelDir, entry)
                if (mustExist) {
                    require(file.isFile) { "Required TTS resource file not found: ${file.absolutePath}" }
                }
                file.absolutePath
            }
    }
}
