package com.dollchestra.aperire.ai.tts

import android.os.DeadObjectException
import com.dollchestra.aperire.ai.client.AiRuntimeClient
import com.dollchestra.aperire.ai.ipc.AiAudioTransferResult
import com.dollchestra.aperire.ai.ipc.IAiRuntimeService
import com.dollchestra.aperire.ai.storage.InstalledTtsModel
import com.dollchestra.aperire.domain.ai.AiRuntimeStatus
import com.dollchestra.aperire.domain.ai.AiTtsModelManifest
import com.dollchestra.aperire.domain.ai.AiTtsVoiceSpec
import com.dollchestra.aperire.domain.reader.TtsAudioFormat
import com.dollchestra.aperire.domain.reader.TtsBackendType
import com.dollchestra.aperire.domain.reader.TtsNeuralArchitecture
import com.dollchestra.aperire.domain.reader.TtsSynthesisRequest
import com.dollchestra.aperire.domain.reader.TtsVoiceInfo
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RemoteNeuralTtsSynthesizerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `prepares synthesizes and transparently recovers after remote process death`() = runBlocking {
        val connectCount = AtomicInteger(0)
        val loadCount = AtomicInteger(0)
        val synthCalls = AtomicInteger(0)

        val client = AiRuntimeClient(
            appContext = null,
            binderConnector = {
                val attempt = connectCount.incrementAndGet()
                FakeAiRuntimeBinder(
                    failFirstSynthesisWithDeadObject = attempt == 1,
                    loadCounter = loadCount,
                    synthCounter = synthCalls,
                )
            },
        )

        val manifest = AiTtsModelManifest(
            id = "kokoro-zh-en",
            displayName = "Kokoro ZH-EN",
            architecture = TtsNeuralArchitecture.Kokoro,
            sampleRateHz = 24_000,
            voices = listOf(
                AiTtsVoiceSpec(speakerId = 0, displayName = "Voice 0", localeTag = "zh-CN"),
                AiTtsVoiceSpec(speakerId = 1, displayName = "Voice 1", localeTag = "en-US"),
            ),
        )
        val synthesizer = RemoteNeuralTtsSynthesizer(
            installedModel = InstalledTtsModel(manifest, tempFolder.newFolder("kokoro")),
            runtimeClient = client,
        )

        assertEquals("neural:kokoro-zh-en", synthesizer.engineInfo.id)
        assertEquals(TtsBackendType.LocalNeural, synthesizer.engineInfo.backendType)
        assertTrue(synthesizer.prepare())
        assertEquals(2, synthesizer.listVoices().size)

        val chunk = synthesizer.synthesize(
            TtsSynthesisRequest(
                text = "Testing remote neural synthesis",
                voiceId = "1",
                speechRate = 1.0f,
                pitch = 1.0f,
            )
        )

        assertEquals(TtsAudioFormat.Pcm16, chunk.format)
        assertEquals(24_000, chunk.sampleRateHz)
        assertEquals(4, chunk.bytes.size)
        assertEquals(2, connectCount.get())
        assertEquals(2, loadCount.get())
        assertEquals(2, synthCalls.get())
    }

    private class FakeAiRuntimeBinder(
        private val failFirstSynthesisWithDeadObject: Boolean,
        private val loadCounter: AtomicInteger,
        private val synthCounter: AtomicInteger,
    ) : IAiRuntimeService.Stub() {

        private val json = Json { encodeDefaults = true }

        override fun getProtocolVersion(): Int = AiRuntimeStatus.PROTOCOL_VERSION

        override fun getStatusJson(): String = json.encodeToString(
            AiRuntimeStatus.serializer(),
            AiRuntimeStatus(ttsReady = true, loadedTtsModelId = "kokoro-zh-en"),
        )

        override fun loadTtsModel(manifestJson: String?, modelDirPath: String?): Boolean {
            loadCounter.incrementAndGet()
            return true
        }

        override fun unloadTtsModel() = Unit

        override fun listTtsVoicesJson(): String = json.encodeToString(
            ListSerializer(TtsVoiceInfo.serializer()),
            listOf(
                TtsVoiceInfo("0", "0", "zh-CN", "Voice 0", TtsBackendType.LocalNeural, false),
                TtsVoiceInfo("1", "1", "en-US", "Voice 1", TtsBackendType.LocalNeural, false),
            ),
        )

        override fun synthesizeTts(text: String?, speakerId: Int, speed: Float): AiAudioTransferResult {
            val call = synthCounter.incrementAndGet()
            if (failFirstSynthesisWithDeadObject && call == 1) {
                throw DeadObjectException("Simulated :ai crash")
            }
            return AiAudioTransferResult.fromPcm16(
                bytes = byteArrayOf(1, 2, 3, 4),
                sampleRateHz = 24_000,
                channelCount = 1,
                preferSharedMemory = false,
            )
        }

        override fun loadEmbeddingModel(manifestJson: String?, modelDirPath: String?): Boolean = false

        override fun unloadEmbeddingModel() = Unit

        override fun embedText(text: String?): FloatArray = FloatArray(0)
    }
}
