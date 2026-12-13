package com.dollchestra.aperire.data.tts

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TtsBackendCapabilities
import com.dollchestra.aperire.domain.reader.TtsBackendListener
import com.dollchestra.aperire.domain.reader.TtsBackendType
import com.dollchestra.aperire.domain.reader.TtsEngineInfo
import com.dollchestra.aperire.domain.reader.TtsPlaybackBackend
import com.dollchestra.aperire.domain.reader.TtsVoiceInfo
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 基于 Android 系统 [TextToSpeech] 的直通朗读后端，支持 `QUEUE_ADD` 句间无缝衔接与字词进度回调，
 * 自动兼容 MultiTTS 等第三方系统语音插件。
 */
class SystemTtsEngine(context: Context) : TtsPlaybackBackend {

    override val backendType: TtsBackendType = TtsBackendType.System
    override val capabilities: TtsBackendCapabilities = TtsBackendCapabilities.SYSTEM_DEFAULT

    private val appContext: Context = context.applicationContext
    private val lifecycleMutex = Mutex()

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var listener: TtsBackendListener? = null

    @Volatile
    private var currentEngineId: String = ""

    @Volatile
    private var currentVoiceId: String = ""

    private val audioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    override fun setListener(listener: TtsBackendListener?) {
        this.listener = listener
    }

    override suspend fun initialize(engineId: String?): Boolean = lifecycleMutex.withLock {
        val requestedId = engineId?.trim().orEmpty()
        val existing = tts
        if (existing != null && (requestedId.isEmpty() || currentEngineId == requestedId)) {
            return@withLock true
        }

        releaseInternal()

        val initialized = withTimeoutOrNull(ENGINE_INIT_TIMEOUT_MS) {
            createAndAwaitInit(requestedId.ifEmpty { null })
        }

        if (initialized == null) {
            Log.w(TAG, "System TTS initialization timed out or failed for engine=$requestedId")
            return@withLock false
        }

        initialized.setAudioAttributes(audioAttributes)
        initialized.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                val id = utteranceId ?: return
                listener?.onStart(id)
            }

            override fun onDone(utteranceId: String?) {
                val id = utteranceId ?: return
                listener?.onDone(id)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                val id = utteranceId ?: return
                listener?.onError(id)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                val id = utteranceId ?: return
                Log.w(TAG, "TTS utterance error code=$errorCode id=$id")
                listener?.onError(id)
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                val id = utteranceId ?: return
                listener?.onRangeStart(id, start, end)
            }
        })

        tts = initialized
        currentEngineId = requestedId.ifEmpty {
            runCatching { initialized.defaultEngine.orEmpty() }.getOrDefault("")
        }
        currentVoiceId = runCatching { initialized.voice?.name.orEmpty() }.getOrDefault("")
        true
    }

    override fun speak(
        utteranceId: String,
        text: String,
        speechRate: Float,
        pitch: Float
    ): Boolean = enqueueInternal(utteranceId, text, speechRate, pitch, TextToSpeech.QUEUE_FLUSH)

    override fun enqueue(
        utteranceId: String,
        text: String,
        speechRate: Float,
        pitch: Float
    ): Boolean = enqueueInternal(utteranceId, text, speechRate, pitch, TextToSpeech.QUEUE_ADD)

    override fun stop() {
        runCatching { tts?.stop() }.getOrNull()
    }

    override fun shutdown() {
        releaseInternal()
    }

    fun listSystemEngines(): List<TtsEngineInfo> {
        val active = tts ?: return emptyList()
        return runCatching {
            active.engines
                .orEmpty()
                .filter { !it.name.isNullOrBlank() }
                .distinctBy { it.name }
                .map { info ->
                    TtsEngineInfo(
                        id = info.name,
                        label = info.label?.takeIf { it.isNotBlank() } ?: info.name,
                        backendType = TtsBackendType.System,
                        capabilities = capabilities
                    )
                }
                .sortedBy { it.label.lowercase(Locale.ROOT) }
        }.getOrDefault(emptyList())
    }

    override fun listVoices(): List<TtsVoiceInfo> {
        val active = tts ?: return emptyList()
        val systemLang = Locale.getDefault().language
        return runCatching {
            active.voices
                .orEmpty()
                .filter { voice ->
                    !voice.name.isNullOrBlank() &&
                        voice.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true
                }
                .map { voice -> voice.toVoiceInfo() }
                .sortedWith(
                    compareByDescending<TtsVoiceInfo> { it.localeTag.startsWith(systemLang, ignoreCase = true) }
                        .thenBy { it.isNetworkRequired }
                        .thenBy { it.displayName.lowercase(Locale.ROOT) }
                )
        }.getOrDefault(emptyList())
    }

    override fun selectVoice(voiceId: String): Boolean {
        val active = tts ?: return false
        return runCatching {
            if (voiceId.isBlank()) {
                val defaultVoice = active.defaultVoice
                if (defaultVoice != null) {
                    active.voice = defaultVoice
                    currentVoiceId = defaultVoice.name.orEmpty()
                } else {
                    currentVoiceId = ""
                }
                return@runCatching true
            }
            val matched = active.voices.orEmpty().firstOrNull { it.name == voiceId }
                ?: return@runCatching false
            val result = active.setVoice(matched)
            if (result == TextToSpeech.SUCCESS) {
                currentVoiceId = matched.name.orEmpty()
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    override fun activeEngineId(): String = currentEngineId

    override fun activeVoiceId(): String = currentVoiceId

    private fun enqueueInternal(
        utteranceId: String,
        text: String,
        speechRate: Float,
        pitch: Float,
        queueMode: Int
    ): Boolean {
        val active = tts ?: return false
        return runCatching {
            active.setSpeechRate(
                speechRate.coerceIn(ReadingSettings.MIN_TTS_SPEECH_RATE, ReadingSettings.MAX_TTS_SPEECH_RATE)
            )
            active.setPitch(
                pitch.coerceIn(ReadingSettings.MIN_TTS_PITCH, ReadingSettings.MAX_TTS_PITCH)
            )
            active.speak(text, queueMode, null, utteranceId) == TextToSpeech.SUCCESS
        }.getOrElse { t ->
            Log.e(TAG, "Failed to enqueue TTS speak mode=$queueMode", t)
            false
        }
    }

    private suspend fun createAndAwaitInit(enginePackage: String?): TextToSpeech? =
        suspendCancellableCoroutine { cont: CancellableContinuation<TextToSpeech?> ->
            val settled = AtomicBoolean(false)
            var instanceRef: TextToSpeech? = null
            val initListener = TextToSpeech.OnInitListener { status ->
                if (!settled.compareAndSet(false, true)) {
                    if (status != TextToSpeech.SUCCESS) {
                        runCatching { instanceRef?.shutdown() }.getOrNull()
                    }
                    return@OnInitListener
                }
                val instance = instanceRef
                if (status == TextToSpeech.SUCCESS && instance != null) {
                    cont.resume(instance)
                } else {
                    runCatching { instance?.shutdown() }.getOrNull()
                    cont.resume(null)
                }
            }

            val created = runCatching {
                if (enginePackage != null) {
                    TextToSpeech(appContext, initListener, enginePackage)
                } else {
                    TextToSpeech(appContext, initListener)
                }
            }.getOrNull()

            if (created == null) {
                if (settled.compareAndSet(false, true)) {
                    cont.resume(null)
                }
                return@suspendCancellableCoroutine
            }

            instanceRef = created
            cont.invokeOnCancellation {
                if (settled.compareAndSet(false, true)) {
                    runCatching { created.shutdown() }.getOrNull()
                }
            }
        }

    private fun releaseInternal() {
        val previous = tts
        tts = null
        currentEngineId = ""
        currentVoiceId = ""
        if (previous != null) {
            runCatching { previous.stop() }.getOrNull()
            runCatching { previous.shutdown() }.getOrNull()
        }
    }

    private fun Voice.toVoiceInfo(): TtsVoiceInfo {
        val localeObj = locale ?: Locale.getDefault()
        val localeTag = localeObj.toLanguageTag()
        val localeLabel = localeObj.getDisplayName(Locale.getDefault()).ifBlank { localeTag }
        val shortName = name.substringAfterLast('#').substringBefore('-').ifBlank { name }
        val displayName = if (shortName.equals(localeTag, ignoreCase = true)) {
            localeLabel
        } else {
            "$localeLabel · $shortName"
        }
        return TtsVoiceInfo(
            id = name,
            name = name,
            localeTag = localeTag,
            displayName = displayName,
            backendType = TtsBackendType.System,
            isNetworkRequired = isNetworkConnectionRequired
        )
    }

    private companion object {
        const val TAG = "SystemTtsEngine"
        const val ENGINE_INIT_TIMEOUT_MS = 5000L
    }
}
