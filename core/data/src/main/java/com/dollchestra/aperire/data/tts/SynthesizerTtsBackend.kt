package com.dollchestra.aperire.data.tts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.dollchestra.aperire.domain.reader.TtsAudioChunk
import com.dollchestra.aperire.domain.reader.TtsAudioFormat
import com.dollchestra.aperire.domain.reader.TtsAudioSynthesizer
import com.dollchestra.aperire.domain.reader.TtsBackendCapabilities
import com.dollchestra.aperire.domain.reader.TtsBackendListener
import com.dollchestra.aperire.domain.reader.TtsBackendType
import com.dollchestra.aperire.domain.reader.TtsPlaybackBackend
import com.dollchestra.aperire.domain.reader.TtsSynthesisRequest
import com.dollchestra.aperire.domain.reader.TtsVoiceInfo
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.LinkedHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 音频流播放器契约，屏蔽底层 `AudioTrack` / 解码实现以便在纯 JVM 环境下验证合成管线。
 */
interface TtsAudioPlayer {
    suspend fun play(chunk: TtsAudioChunk, onPlaybackStarted: () -> Unit)
    fun pause(): Boolean
    fun resume(): Boolean
    fun stop()
    fun release()
}

/**
 * 压缩音频格式解码扩展口（如 MP3 / Opus），供后续 HTTP TTS 接入压缩流时按需挂载。
 */
fun interface TtsAudioDecoder {
    fun decodeToPcm16(chunk: TtsAudioChunk): TtsAudioChunk
}

/**
 * 共享预合成音频管线后端：统一托管 HTTP / OpenAI 兼容接口与端侧离线神经模型（Sherpa-ONNX / Kokoro）。
 *
 * `speak()` 清空旧管线并立即合成播放，`enqueue()` 并发预合成后续语句并按序无缝送入 [TtsAudioPlayer]，
 * 同时通过字节上限 LRU 缓存复用近期合成结果，并支持原地暂停与恢复。
 */
class SynthesizerTtsBackend(
    private val synthesizer: TtsAudioSynthesizer,
    private val audioPlayer: TtsAudioPlayer = PcmAudioTrackPlayer(),
    private val synthesisDispatcher: CoroutineDispatcher = Dispatchers.IO,
    maxCacheBytes: Int = DEFAULT_MAX_CACHE_BYTES
) : TtsPlaybackBackend {

    override val backendType: TtsBackendType
        get() = synthesizer.engineInfo.backendType

    override val capabilities: TtsBackendCapabilities
        get() = synthesizer.engineInfo.capabilities

    private val scope = CoroutineScope(SupervisorJob() + synthesisDispatcher)
    private val cache = TtsAudioMemoryCache(maxCacheBytes)
    private val generation = AtomicLong(0L)
    private val pausedState = MutableStateFlow(false)
    private val queueLock = Any()

    @Volatile
    private var listener: TtsBackendListener? = null

    @Volatile
    private var selectedVoiceId: String = ""

    @Volatile
    private var prepared: Boolean = false

    private var activeQueue: Channel<QueuedSynthesis>? = null
    private var consumerJob: Job? = null
    private val pendingJobs = ArrayList<Deferred<TtsAudioChunk>>()

    override fun setListener(listener: TtsBackendListener?) {
        this.listener = listener
    }

    override suspend fun initialize(engineId: String?): Boolean {
        if (prepared) return true
        val ok = runCatching { synthesizer.prepare() }.getOrDefault(false)
        prepared = ok
        if (ok && selectedVoiceId.isBlank()) {
            selectedVoiceId = synthesizer.listVoices().firstOrNull()?.id.orEmpty()
        }
        return ok
    }

    override fun speak(
        utteranceId: String,
        text: String,
        speechRate: Float,
        pitch: Float
    ): Boolean {
        if (!prepared) return false
        val gen = resetPipelineLocked()
        return submitLocked(gen, utteranceId, text, speechRate, pitch)
    }

    override fun enqueue(
        utteranceId: String,
        text: String,
        speechRate: Float,
        pitch: Float
    ): Boolean {
        if (!prepared) return false
        val currentGen = generation.get()
        if (currentGen == 0L || activeQueue == null) {
            return speak(utteranceId, text, speechRate, pitch)
        }
        return submitLocked(currentGen, utteranceId, text, speechRate, pitch)
    }

    override fun pause(): Boolean {
        if (generation.get() == 0L) return false
        pausedState.value = true
        audioPlayer.pause()
        return true
    }

    override fun resume(): Boolean {
        if (generation.get() == 0L) return false
        pausedState.value = false
        audioPlayer.resume()
        return true
    }

    override fun stop() {
        synchronized(queueLock) {
            generation.incrementAndGet()
            pausedState.value = false
            cancelActivePipelineLocked()
        }
        audioPlayer.stop()
    }

    override fun shutdown() {
        stop()
        prepared = false
        cache.clear()
        audioPlayer.release()
        runCatching { synthesizer.release() }.onFailure { Log.w(TAG, "Synthesizer release failed", it) }
        scope.cancel()
    }

    override fun listVoices(): List<TtsVoiceInfo> = synthesizer.listVoices()

    override fun selectVoice(voiceId: String): Boolean {
        val voices = synthesizer.listVoices()
        if (voiceId.isBlank()) {
            selectedVoiceId = voices.firstOrNull()?.id.orEmpty()
            return true
        }
        val exists = voices.isEmpty() || voices.any { it.id == voiceId }
        if (!exists) return false
        selectedVoiceId = voiceId
        return true
    }

    override fun activeEngineId(): String = synthesizer.engineInfo.id

    override fun activeVoiceId(): String = selectedVoiceId

    private fun resetPipelineLocked(): Long = synchronized(queueLock) {
        val nextGen = generation.incrementAndGet()
        pausedState.value = false
        cancelActivePipelineLocked()
        audioPlayer.stop()

        val channel = Channel<QueuedSynthesis>(Channel.UNLIMITED)
        activeQueue = channel
        consumerJob = scope.launch { consumeQueue(nextGen, channel) }
        nextGen
    }

    private fun cancelActivePipelineLocked() {
        activeQueue?.close()
        activeQueue = null
        consumerJob?.cancel()
        consumerJob = null
        for (job in pendingJobs) {
            job.cancel()
        }
        pendingJobs.clear()
    }

    private fun submitLocked(
        expectedGen: Long,
        utteranceId: String,
        text: String,
        speechRate: Float,
        pitch: Float
    ): Boolean = synchronized(queueLock) {
        if (generation.get() != expectedGen) return false
        val channel = activeQueue ?: return false
        val request = TtsSynthesisRequest(
            text = text,
            voiceId = selectedVoiceId,
            speechRate = speechRate,
            pitch = pitch
        )
        val cacheKey = CacheKey(
            engineId = synthesizer.engineInfo.id,
            voiceId = request.voiceId,
            speechRateBits = request.speechRate.toBits(),
            pitchBits = request.pitch.toBits(),
            text = request.text
        )
        val deferred = scope.async {
            cache.get(cacheKey) ?: synthesizer.synthesize(request).also { chunk ->
                cache.put(cacheKey, chunk)
            }
        }
        pendingJobs.add(deferred)
        deferred.invokeOnCompletion {
            synchronized(queueLock) { pendingJobs.remove(deferred) }
        }
        channel.trySend(QueuedSynthesis(utteranceId, deferred)).isSuccess
    }

    private suspend fun consumeQueue(expectedGen: Long, channel: Channel<QueuedSynthesis>) {
        for (item in channel) {
            if (!processQueuedItem(expectedGen, item)) return
        }
    }

    private suspend fun processQueuedItem(expectedGen: Long, item: QueuedSynthesis): Boolean {
        if (!isGenerationActive(expectedGen)) return false
        awaitUnpaused(expectedGen)
        if (!isGenerationActive(expectedGen)) return false

        val chunk = awaitSynthesizedChunk(expectedGen, item) ?: return false
        if (!isGenerationActive(expectedGen)) return false
        awaitUnpaused(expectedGen)
        if (!isGenerationActive(expectedGen)) return false

        return playSynthesizedChunk(expectedGen, item.utteranceId, chunk)
    }

    private suspend fun awaitSynthesizedChunk(
        expectedGen: Long,
        item: QueuedSynthesis
    ): TtsAudioChunk? = runCatching {
        item.deferredChunk.await()
    }.getOrElse { t ->
        if (t is CancellationException) throw t
        Log.w(TAG, "Synthesis failed for id=${item.utteranceId}", t)
        if (isGenerationActive(expectedGen)) {
            listener?.onError(item.utteranceId)
        }
        null
    }

    private suspend fun playSynthesizedChunk(
        expectedGen: Long,
        utteranceId: String,
        chunk: TtsAudioChunk
    ): Boolean {
        val notifiedStart = AtomicBoolean(false)
        return runCatching {
            audioPlayer.play(chunk) {
                if (isGenerationActive(expectedGen) && notifiedStart.compareAndSet(false, true)) {
                    listener?.onStart(utteranceId)
                }
            }
            if (isGenerationActive(expectedGen)) {
                if (notifiedStart.compareAndSet(false, true)) {
                    listener?.onStart(utteranceId)
                }
                listener?.onDone(utteranceId)
            }
            true
        }.getOrElse { t ->
            if (t is CancellationException) throw t
            Log.w(TAG, "Audio playback failed for id=$utteranceId", t)
            if (isGenerationActive(expectedGen)) {
                listener?.onError(utteranceId)
            }
            false
        }
    }

    private fun isGenerationActive(expectedGen: Long): Boolean = generation.get() == expectedGen

    private suspend fun awaitUnpaused(expectedGen: Long) {
        if (!pausedState.value) return
        pausedState.first { paused -> !paused || generation.get() != expectedGen }
    }

    private data class QueuedSynthesis(
        val utteranceId: String,
        val deferredChunk: Deferred<TtsAudioChunk>
    )

    private data class CacheKey(
        val engineId: String,
        val voiceId: String,
        val speechRateBits: Int,
        val pitchBits: Int,
        val text: String
    )

    private class TtsAudioMemoryCache(private val maxBytes: Int) {
        private val entries = LinkedHashMap<CacheKey, TtsAudioChunk>(16, 0.75f, true)
        private var currentBytes = 0

        @Synchronized
        fun get(key: CacheKey): TtsAudioChunk? = entries[key]

        @Synchronized
        fun put(key: CacheKey, chunk: TtsAudioChunk) {
            val size = chunk.bytes.size
            if (maxBytes <= 0 || size <= 0 || size > maxBytes) return
            val previous = entries.put(key, chunk)
            if (previous != null) {
                currentBytes -= previous.bytes.size
            }
            currentBytes += size
            val iterator = entries.entries.iterator()
            while (currentBytes > maxBytes && iterator.hasNext()) {
                val eldest = iterator.next()
                currentBytes -= eldest.value.bytes.size
                iterator.remove()
            }
        }

        @Synchronized
        fun clear() {
            entries.clear()
            currentBytes = 0
        }
    }

    companion object {
        private const val TAG = "SynthesizerTtsBackend"
        const val DEFAULT_MAX_CACHE_BYTES = 12 * 1024 * 1024
    }
}

/**
 * 基于 Android [AudioTrack] 的低延迟 PCM16/WAV 播放器，支持原地暂停恢复与无截断尾音排空。
 */
class PcmAudioTrackPlayer(
    private val fallbackDecoder: TtsAudioDecoder? = null
) : TtsAudioPlayer {

    private val trackLock = Any()
    private val paused = MutableStateFlow(false)
    private val stopped = AtomicBoolean(false)

    @Volatile
    private var activeTrack: AudioTrack? = null

    @Volatile
    private var activeDrainSignal: CompletableDeferred<Unit>? = null

    override suspend fun play(chunk: TtsAudioChunk, onPlaybackStarted: () -> Unit) {
        val pcmChunk = resolvePcm16(chunk)
        if (pcmChunk.bytes.isEmpty()) {
            onPlaybackStarted()
            return
        }

        stopped.set(false)
        val channelMask = if (pcmChunk.channelCount >= 2) {
            AudioFormat.CHANNEL_OUT_STEREO
        } else {
            AudioFormat.CHANNEL_OUT_MONO
        }
        val bytesPerFrame = pcmChunk.channelCount.coerceAtLeast(1) * BYTES_PER_PCM16_SAMPLE
        val totalFrames = pcmChunk.bytes.size / bytesPerFrame
        if (totalFrames <= 0) {
            onPlaybackStarted()
            return
        }

        val minBuf = AudioTrack.getMinBufferSize(
            pcmChunk.sampleRateHz,
            channelMask,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(MIN_BUFFER_BYTES)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(pcmChunk.sampleRateHz)
                    .setChannelMask(channelMask)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(minBuf * 2)
            .build()

        val drainSignal = CompletableDeferred<Unit>()
        synchronized(trackLock) {
            if (stopped.get()) {
                runCatching { track.release() }.getOrNull()
                return
            }
            activeTrack = track
            activeDrainSignal = drainSignal
        }

        track.setNotificationMarkerPosition(totalFrames)
        track.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
            override fun onMarkerReached(t: AudioTrack?) {
                drainSignal.complete(Unit)
            }

            override fun onPeriodicNotification(t: AudioTrack?) = Unit
        })

        try {
            withContext(Dispatchers.IO) {
                track.play()
                onPlaybackStarted()
                var offset = 0
                var writeActive = true
                val data = pcmChunk.bytes
                while (offset < data.size && !stopped.get() && writeActive) {
                    if (paused.value) {
                        paused.first { isPaused -> !isPaused || stopped.get() }
                    }
                    if (!stopped.get()) {
                        val toWrite = minOf(WRITE_CHUNK_BYTES, data.size - offset)
                        val written = track.write(data, offset, toWrite, AudioTrack.WRITE_BLOCKING)
                        if (written > 0) {
                            offset += written
                        } else {
                            writeActive = false
                        }
                    }
                }
                if (!stopped.get() && offset >= data.size) {
                    drainSignal.await()
                }
            }
        } finally {
            synchronized(trackLock) {
                if (activeTrack === track) {
                    activeTrack = null
                }
                if (activeDrainSignal === drainSignal) {
                    activeDrainSignal = null
                }
            }
            drainSignal.complete(Unit)
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.stop()
                }
                track.release()
            }.getOrNull()
        }
    }

    override fun pause(): Boolean {
        val track = synchronized(trackLock) { activeTrack } ?: return false
        paused.value = true
        return runCatching {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.pause()
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    override fun resume(): Boolean {
        val track = synchronized(trackLock) { activeTrack } ?: return false
        paused.value = false
        return runCatching {
            if (track.playState == AudioTrack.PLAYSTATE_PAUSED) {
                track.play()
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    override fun stop() {
        stopped.set(true)
        paused.value = false
        val track: AudioTrack?
        val signal: CompletableDeferred<Unit>?
        synchronized(trackLock) {
            track = activeTrack
            signal = activeDrainSignal
        }
        signal?.complete(Unit)
        if (track != null) {
            runCatching {
                track.pause()
                track.flush()
                track.stop()
            }.getOrNull()
        }
    }

    override fun release() {
        stop()
    }

    private fun resolvePcm16(chunk: TtsAudioChunk): TtsAudioChunk = when (chunk.format) {
        TtsAudioFormat.Pcm16 -> chunk
        TtsAudioFormat.Wav -> WavPcmExtractor.extractPcm16(chunk)
        TtsAudioFormat.Mp3,
        TtsAudioFormat.Opus -> {
            val decoder = fallbackDecoder
                ?: throw UnsupportedOperationException("No decoder configured for ${chunk.format}")
            decoder.decodeToPcm16(chunk)
        }
    }

    private companion object {
        const val BYTES_PER_PCM16_SAMPLE = 2
        const val MIN_BUFFER_BYTES = 4096
        const val WRITE_CHUNK_BYTES = 4096
    }
}

/**
 * 零依赖 RIFF/WAV 容器解包器，提取标准 PCM16 数据体与真实采样率/声道数。
 */
internal object WavPcmExtractor {

    private const val RIFF_MAGIC_BYTES = 4
    private const val RIFF_HEADER_SIZE = 12
    private const val CHUNK_HEADER_SIZE = 8
    private const val FMT_MIN_SIZE = 16

    fun extractPcm16(chunk: TtsAudioChunk): TtsAudioChunk {
        val bytes = chunk.bytes
        if (bytes.size < RIFF_HEADER_SIZE + CHUNK_HEADER_SIZE) {
            return chunk.copy(format = TtsAudioFormat.Pcm16)
        }
        if (String(bytes, 0, RIFF_MAGIC_BYTES, Charsets.US_ASCII) != "RIFF") {
            return chunk.copy(format = TtsAudioFormat.Pcm16)
        }

        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var sampleRate = chunk.sampleRateHz
        var channels = chunk.channelCount
        var offset = RIFF_HEADER_SIZE

        while (offset + CHUNK_HEADER_SIZE <= bytes.size) {
            val id = String(bytes, offset, 4, Charsets.US_ASCII)
            val size = buffer.getInt(offset + 4).coerceAtLeast(0)
            val bodyStart = offset + CHUNK_HEADER_SIZE
            val bodyEnd = (bodyStart + size).coerceAtMost(bytes.size)

            if (id == "fmt " && bodyEnd - bodyStart >= FMT_MIN_SIZE) {
                channels = buffer.getShort(bodyStart + 2).toInt().coerceAtLeast(1)
                sampleRate = buffer.getInt(bodyStart + 4).coerceAtLeast(8_000)
            } else if (id == "data") {
                return TtsAudioChunk(
                    bytes = bytes.copyOfRange(bodyStart, bodyEnd),
                    format = TtsAudioFormat.Pcm16,
                    sampleRateHz = sampleRate,
                    channelCount = channels,
                    wordBoundaries = chunk.wordBoundaries
                )
            }
            offset = bodyEnd + (size and 1)
        }
        return chunk.copy(format = TtsAudioFormat.Pcm16)
    }
}
