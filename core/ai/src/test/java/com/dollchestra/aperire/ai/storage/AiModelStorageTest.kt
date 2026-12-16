package com.dollchestra.aperire.ai.storage

import com.dollchestra.aperire.domain.ai.AiTtsModelManifest
import com.dollchestra.aperire.domain.reader.TtsNeuralArchitecture
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiModelStorageTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `writes discovers ignores invalid manifests and deletes models`() {
        val storage = AiModelStorage(tempFolder.newFolder("models"))
        val manifest = AiTtsModelManifest(
            id = "kokoro-zh-en",
            displayName = "Kokoro ZH-EN",
            architecture = TtsNeuralArchitecture.Kokoro,
            modelFile = "model.int8.onnx",
            voicesFile = "voices.bin",
            tokensFile = "tokens.txt",
        )

        storage.writeTtsManifest(manifest)
        val brokenDir = File(storage.ttsRootDir, "corrupted").apply { mkdirs() }
        File(brokenDir, AiTtsModelManifest.MANIFEST_FILE_NAME).writeText("{not-json")

        val installed = storage.listInstalledTtsModels()
        assertEquals(1, installed.size)
        assertEquals("kokoro-zh-en", installed.first().manifest.id)

        assertTrue(storage.deleteTtsModel("kokoro-zh-en"))
        assertTrue(storage.listInstalledTtsModels().isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects path traversal model IDs`() {
        val storage = AiModelStorage(tempFolder.newFolder("models"))
        storage.ttsModelDir("../escape")
    }
}
