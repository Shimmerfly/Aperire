package com.dollchestra.aperire.data.tts

import com.dollchestra.aperire.domain.reader.TtsAudioChunk
import com.dollchestra.aperire.domain.reader.TtsAudioFormat
import com.dollchestra.aperire.domain.reader.TtsAudioSynthesizer
import com.dollchestra.aperire.domain.reader.TtsBackendCapabilities
import com.dollchestra.aperire.domain.reader.TtsBackendListener
import com.dollchestra.aperire.domain.reader.TtsBackendType
import com.dollchestra.aperire.domain.reader.TtsEngineInfo
import com.dollchestra.aperire.domain.reader.TtsSynthesisRequest
import com.dollchestra.aperire.domain.reader.TtsVoiceInfo
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SynthesizerTtsBackendTest {

    @Test
    fun speakAndEnqueue_prefetchesNextSentenceConcurrentlyAndCachesResult() = runBlocking {
        val synthCount = AtomicInteger(0)
        val secondStarted = CompletableDeferred<Unit>()
        val releaseFirstPlayback = CompletableDeferred<Unit>()
        val allDone = CompletableDeferred<Unit>()
        val events = CopyOnWriteArrayList<String>()

        val synthesizer = FakeSynthesizer { req ->
            synthCount.incrementAndGet()
            if (req.text == "second") {
                secondStarted.complete(Unit)
            }
            TtsAudioChunk(
                bytes = req.text.toByteArray(),
                format = TtsAudioFormat.Pcm16,
                sampleRateHz = 24_000
            )
        }

        val player = FakeAudioPlayer(
            onPlay = { chunk, onStart ->
                onStart()
                if (chunk.bytes.decodeToString() == "first") {
                    releaseFirstPlayback.await()
                }
            }
        )

        val backend = SynthesizerTtsBackend(
            synthesizer = synthesizer,
            audioPlayer = player,
            synthesisDispatcher = Dispatchers.Default
        )
        backend.setListener(object : TtsBackendListener {
            override fun onStart(utteranceId: String) {
                events.add("start:$utteranceId")
            }

            override fun onDone(utteranceId: String) {
                events.add("done:$utteranceId")
                if (utteranceId == "u2") {
                    allDone.complete(Unit)
                }
            }

            override fun onError(utteranceId: String) {
                events.add("error:$utteranceId")
            }
        })

        assertTrue(backend.initialize())
        assertTrue(backend.speak("u1", "first", 1.0f, 1.0f))
        assertTrue(backend.enqueue("u2", "second", 1.0f, 1.0f))

        withTimeout(3_000L) { secondStarted.await() }
        assertEquals(2, synthCount.get())

        releaseFirstPlayback.complete(Unit)
        withTimeout(3_000L) { allDone.await() }
        assertEquals(listOf("start:u1", "done:u1", "start:u2", "done:u2"), events)

        val replayDone = CompletableDeferred<Unit>()
        backend.setListener(object : TtsBackendListener {
            override fun onStart(utteranceId: String) = Unit
            override fun onDone(utteranceId: String) {
                if (utteranceId == "u2_replay") replayDone.complete(Unit)
            }
            override fun onError(utteranceId: String) = Unit
        })
        assertTrue(backend.speak("u2_replay", "second", 1.0f, 1.0f))
        withTimeout(3_000L) { replayDone.await() }
        assertEquals(2, synthCount.get())

        backend.shutdown()
    }

    @Test
    fun pauseAndResume_delegatesToAudioPlayerInPlaceWithoutReSynthesizing() = runBlocking {
        val synthCount = AtomicInteger(0)
        val started = CompletableDeferred<Unit>()
        val finishPlay = CompletableDeferred<Unit>()
        val done = CompletableDeferred<Unit>()

        val synthesizer = FakeSynthesizer { req ->
            synthCount.incrementAndGet()
            TtsAudioChunk(req.text.toByteArray(), TtsAudioFormat.Pcm16)
        }
        val player = FakeAudioPlayer(
            onPlay = { _, onStart ->
                onStart()
                started.complete(Unit)
                finishPlay.await()
            }
        )

        val backend = SynthesizerTtsBackend(
            synthesizer = synthesizer,
            audioPlayer = player,
            synthesisDispatcher = Dispatchers.Default
        )
        backend.setListener(object : TtsBackendListener {
            override fun onStart(utteranceId: String) = Unit
            override fun onDone(utteranceId: String) {
                done.complete(Unit)
            }
            override fun onError(utteranceId: String) = Unit
        })

        assertTrue(backend.initialize())
        assertTrue(backend.speak("u1", "hello", 1.0f, 1.0f))
        withTimeout(3_000L) { started.await() }

        assertTrue(backend.pause())
        assertEquals(1, player.pauseCalls.get())

        assertTrue(backend.resume())
        assertEquals(1, player.resumeCalls.get())

        finishPlay.complete(Unit)
        withTimeout(3_000L) { done.await() }
        assertEquals(1, synthCount.get())

        backend.shutdown()
    }

    @Test
    fun wavPcmExtractor_parsesHeaderSampleRateChannelsAndPayload() {
        val pcmPayload = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val wavBytes = buildWavBytes(sampleRate = 22_050, channels = 2, pcm = pcmPayload)

        val extracted = WavPcmExtractor.extractPcm16(
            TtsAudioChunk(bytes = wavBytes, format = TtsAudioFormat.Wav)
        )

        assertEquals(TtsAudioFormat.Pcm16, extracted.format)
        assertEquals(22_050, extracted.sampleRateHz)
        assertEquals(2, extracted.channelCount)
        assertArrayEquals(pcmPayload, extracted.bytes)
    }

    private fun buildWavBytes(sampleRate: Int, channels: Int, pcm: ByteArray): ByteArray {
        val totalSize = 44 + pcm.size
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(totalSize - 8)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(1)
        buf.putShort(channels.toShort())
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * channels * 2)
        buf.putShort((channels * 2).toShort())
        buf.putShort(16)
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(pcm.size)
        buf.put(pcm)
        return buf.array()
    }

    private class FakeSynthesizer(
        private val synth: suspend (TtsSynthesisRequest) -> TtsAudioChunk
    ) : TtsAudioSynthesizer {
        override val engineInfo = TtsEngineInfo(
            id = "http:test",
            label = "Test HTTP",
            backendType = TtsBackendType.HttpApi,
            capabilities = TtsBackendCapabilities.HTTP_API_DEFAULT
        )

        override fun listVoices(): List<TtsVoiceInfo> = Collections.singletonList(
            TtsVoiceInfo(
                id = "alloy",
                name = "alloy",
                localeTag = "en-US",
                displayName = "Alloy",
                backendType = TtsBackendType.HttpApi,
                isNetworkRequired = true
            )
        )

        override suspend fun synthesize(request: TtsSynthesisRequest): TtsAudioChunk = synth(request)
    }

    private class FakeAudioPlayer(
        private val onPlay: suspend (TtsAudioChunk, () -> Unit) -> Unit
    ) : TtsAudioPlayer {
        val pauseCalls = AtomicInteger(0)
        val resumeCalls = AtomicInteger(0)
        val stopCalls = AtomicInteger(0)

        override suspend fun play(chunk: TtsAudioChunk, onPlaybackStarted: () -> Unit) {
            onPlay(chunk, onPlaybackStarted)
        }

        override fun pause(): Boolean {
            pauseCalls.incrementAndGet()
            return true
        }

        override fun resume(): Boolean {
            resumeCalls.incrementAndGet()
            return true
        }

        override fun stop() {
            stopCalls.incrementAndGet()
        }

        override fun release() = Unit
    }
}
