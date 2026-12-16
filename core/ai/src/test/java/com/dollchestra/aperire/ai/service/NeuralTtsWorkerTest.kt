package com.dollchestra.aperire.ai.service

import com.dollchestra.aperire.domain.ai.AiTtsModelManifest
import com.dollchestra.aperire.domain.reader.TtsNeuralArchitecture
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NeuralTtsWorkerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `skips redundant load and releases previous engine on switch`() {
        val created = mutableListOf<FakeEngine>()
        val worker = NeuralTtsWorker { manifest, _ ->
            FakeEngine(
                sampleRateHz = manifest.sampleRateHz,
                numSpeakers = manifest.speakerCount,
            ).also(created::add)
        }

        val dirA = tempFolder.newFolder("modelA")
        val dirB = tempFolder.newFolder("modelB")
        val manifestA = AiTtsModelManifest(
            id = "kokoro-a",
            displayName = "Kokoro A",
            architecture = TtsNeuralArchitecture.Kokoro,
            sampleRateHz = 24_000,
            speakerCount = 3,
        )
        val manifestB = AiTtsModelManifest(
            id = "matcha-b",
            displayName = "Matcha B",
            architecture = TtsNeuralArchitecture.Matcha,
            sampleRateHz = 22_050,
            speakerCount = 1,
        )

        assertTrue(worker.loadModel(manifestA, dirA))
        assertTrue(worker.loadModel(manifestA, dirA))
        assertEquals(1, created.size)
        assertFalse(created[0].released)

        val pcm = worker.synthesize("Hello", speakerId = 1, speed = 1.1f)
        assertEquals(24_000, pcm.sampleRateHz)
        assertEquals(4, pcm.bytes.size)
        assertEquals(3, worker.listVoices().size)

        assertTrue(worker.loadModel(manifestB, dirB))
        assertEquals(2, created.size)
        assertTrue(created[0].released)
        assertFalse(created[1].released)
        assertEquals("matcha-b", worker.status("com.dollchestra.aperire:ai").loadedTtsModelId)

        worker.unload()
        assertTrue(created[1].released)
        assertFalse(worker.status("com.dollchestra.aperire:ai").ttsReady)
    }

    private class FakeEngine(
        override val sampleRateHz: Int,
        override val numSpeakers: Int,
    ) : NeuralTtsEngine {
        var released = false

        override fun generate(text: String, speakerId: Int, speed: Float): FloatArray =
            floatArrayOf(0.5f, -0.5f)

        override fun release() {
            released = true
        }
    }
}
