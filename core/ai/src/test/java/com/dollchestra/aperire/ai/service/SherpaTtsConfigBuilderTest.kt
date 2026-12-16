package com.dollchestra.aperire.ai.service

import com.dollchestra.aperire.domain.ai.AiTtsModelManifest
import com.dollchestra.aperire.domain.reader.TtsNeuralArchitecture
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SherpaTtsConfigBuilderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `builds Kokoro config with resolved relative paths`() {
        val dir = tempFolder.newFolder("kokoro")
        File(dir, "model.int8.onnx").writeText("stub")
        File(dir, "voices.bin").writeText("stub")
        File(dir, "tokens.txt").writeText("stub")
        File(dir, "lexicon-zh.txt").writeText("stub")
        File(dir, "lexicon-us-en.txt").writeText("stub")
        val dataDir = File(dir, "espeak-ng-data").apply { mkdirs() }

        val manifest = AiTtsModelManifest(
            id = "kokoro-v1_1",
            displayName = "Kokoro Multi-Lang",
            architecture = TtsNeuralArchitecture.Kokoro,
            modelFile = "model.int8.onnx",
            voicesFile = "voices.bin",
            tokensFile = "tokens.txt",
            lexiconFiles = listOf("lexicon-zh.txt", "lexicon-us-en.txt"),
            dataDir = "espeak-ng-data",
        )

        val config = SherpaTtsConfigBuilder.build(manifest, dir, numThreads = 3)
        assertEquals(File(dir, "model.int8.onnx").absolutePath, config.model.kokoro.model)
        assertEquals(File(dir, "voices.bin").absolutePath, config.model.kokoro.voices)
        assertEquals(File(dir, "tokens.txt").absolutePath, config.model.kokoro.tokens)
        assertEquals(dataDir.absolutePath, config.model.kokoro.dataDir)
        assertEquals(
            "${File(dir, "lexicon-zh.txt").absolutePath},${File(dir, "lexicon-us-en.txt").absolutePath}",
            config.model.kokoro.lexicon,
        )
        assertEquals(3, config.model.numThreads)
    }

    @Test
    fun `builds Matcha config with acoustic model and vocoder`() {
        val dir = tempFolder.newFolder("matcha")
        File(dir, "model-steps-3.onnx").writeText("stub")
        File(dir, "vocos-22khz-univ.onnx").writeText("stub")
        File(dir, "tokens.txt").writeText("stub")
        File(dir, "lexicon.txt").writeText("stub")

        val manifest = AiTtsModelManifest(
            id = "matcha-zh-en",
            displayName = "Matcha ZH-EN",
            architecture = TtsNeuralArchitecture.Matcha,
            acousticModelFile = "model-steps-3.onnx",
            vocoderFile = "vocos-22khz-univ.onnx",
            tokensFile = "tokens.txt",
            lexiconFiles = listOf("lexicon.txt"),
        )

        val config = SherpaTtsConfigBuilder.build(manifest, dir, numThreads = 2)
        assertEquals(File(dir, "model-steps-3.onnx").absolutePath, config.model.matcha.acousticModel)
        assertEquals(File(dir, "vocos-22khz-univ.onnx").absolutePath, config.model.matcha.vocoder)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `fails fast when required model file is missing`() {
        val dir = tempFolder.newFolder("broken")
        File(dir, "tokens.txt").writeText("stub")

        val manifest = AiTtsModelManifest(
            id = "broken-kokoro",
            displayName = "Broken",
            architecture = TtsNeuralArchitecture.Kokoro,
            modelFile = "missing.onnx",
            voicesFile = "voices.bin",
            tokensFile = "tokens.txt",
        )

        SherpaTtsConfigBuilder.build(manifest, dir)
    }

    @Test
    fun `defaultThreadCount stays within bounded range`() {
        val threads = SherpaTtsConfigBuilder.defaultThreadCount()
        assertTrue(threads in 2..4)
    }
}
