package com.dollchestra.aperire.ai.client

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.DeadObjectException
import android.os.IBinder
import android.util.Log
import com.dollchestra.aperire.ai.ipc.IAiRuntimeService
import com.dollchestra.aperire.ai.service.AiRuntimeService
import com.dollchestra.aperire.domain.ai.AiRuntimeStatus
import com.dollchestra.aperire.domain.ai.AiTtsModelManifest
import com.dollchestra.aperire.domain.reader.TtsAudioChunk
import com.dollchestra.aperire.domain.reader.TtsAudioFormat
import com.dollchestra.aperire.domain.reader.TtsVoiceInfo
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * 主进程侧 `:ai` 运行时 IPC 客户端。
 *
 * 托管 `bindService` 惰性建连、连接/合成超时看门狗及 `DeathRecipient` 进程崩溃自愈，
 * 确保 `:ai` 进程因 Native 异常或 LMK 退出时主进程不受波及且下次调用可自动重建连接。
 */
class AiRuntimeClient internal constructor(
    private val appContext: Context?,
    private val binderConnector: (suspend () -> IAiRuntimeService)? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val connectTimeoutMs: Long = DEFAULT_CONNECT_TIMEOUT_MS,
    private val synthesisTimeoutMs: Long = DEFAULT_SYNTHESIS_TIMEOUT_MS,
) {

    constructor(
        context: Context,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        connectTimeoutMs: Long = DEFAULT_CONNECT_TIMEOUT_MS,
        synthesisTimeoutMs: Long = DEFAULT_SYNTHESIS_TIMEOUT_MS,
    ) : this(
        appContext = context.applicationContext,
        binderConnector = null,
        ioDispatcher = ioDispatcher,
        connectTimeoutMs = connectTimeoutMs,
        synthesisTimeoutMs = synthesisTimeoutMs,
    )

    private val connectionMutex = Mutex()
    private val stateLock = Any()
    private val asyncScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    @Volatile
    private var serviceProxy: IAiRuntimeService? = null

    private var activeConnection: ServiceConnection? = null
    private var linkedBinder: IBinder? = null

    private val deathRecipient = IBinder.DeathRecipient {
        Log.w(TAG, ":ai runtime process died; clearing IPC proxy for auto-reconnect")
        clearConnectionState(unbindFromContext = false)
    }

    suspend fun getStatus(): AiRuntimeStatus? = withContext(ioDispatcher) {
        runCatching {
            val service = ensureConnected()
            val raw = service.statusJson
            if (raw.isNullOrBlank()) null else json.decodeFromString(AiRuntimeStatus.serializer(), raw)
        }.onFailure { t ->
            if (t is DeadObjectException) clearConnectionState(unbindFromContext = true)
            Log.w(TAG, "Failed to query :ai runtime status", t)
        }.getOrNull()
    }

    suspend fun loadTtsModel(manifest: AiTtsModelManifest, modelDir: File): Boolean = withContext(ioDispatcher) {
        val manifestJson = json.encodeToString(AiTtsModelManifest.serializer(), manifest)
        try {
            val service = ensureConnected()
            service.loadTtsModel(manifestJson, modelDir.absolutePath)
        } catch (e: DeadObjectException) {
            Log.w(TAG, "Reconnecting :ai process after DeadObjectException during loadTtsModel", e)
            clearConnectionState(unbindFromContext = true)
            val reconnected = ensureConnected()
            reconnected.loadTtsModel(manifestJson, modelDir.absolutePath)
        }
    }

    suspend fun unloadTtsModel() = withContext(ioDispatcher) {
        val service = serviceProxy ?: return@withContext
        runCatching { service.unloadTtsModel() }
            .onFailure { t ->
                if (t is DeadObjectException) clearConnectionState(unbindFromContext = true)
            }
    }

    fun unloadTtsModelAsync() {
        asyncScope.launch {
            unloadTtsModel()
        }
    }

    suspend fun listTtsVoices(): List<TtsVoiceInfo> = withContext(ioDispatcher) {
        runCatching {
            val service = ensureConnected()
            val raw = service.listTtsVoicesJson()
            if (raw.isNullOrBlank()) {
                emptyList()
            } else {
                json.decodeFromString(ListSerializer(TtsVoiceInfo.serializer()), raw)
            }
        }.onFailure { t ->
            if (t is DeadObjectException) clearConnectionState(unbindFromContext = true)
        }.getOrDefault(emptyList())
    }

    suspend fun synthesizeTts(
        text: String,
        speakerId: Int,
        speed: Float,
    ): TtsAudioChunk = withContext(ioDispatcher) {
        withTimeout(synthesisTimeoutMs) {
            val service = ensureConnected()
            val transfer = try {
                service.synthesizeTts(text, speakerId, speed)
            } catch (e: DeadObjectException) {
                clearConnectionState(unbindFromContext = true)
                throw e
            }
            checkNotNull(transfer) { "Empty IPC synthesis response from :ai service" }
            try {
                check(transfer.isSuccess) {
                    transfer.errorMessage ?: "Neural TTS synthesis failed in :ai process"
                }
                val bytes = transfer.readBytesAndClose()
                TtsAudioChunk(
                    bytes = bytes,
                    format = TtsAudioFormat.Pcm16,
                    sampleRateHz = transfer.sampleRateHz,
                    channelCount = transfer.channelCount.coerceAtLeast(1),
                )
            } finally {
                transfer.close()
            }
        }
    }

    fun disconnect() {
        clearConnectionState(unbindFromContext = true)
    }

    private suspend fun ensureConnected(): IAiRuntimeService {
        serviceProxy?.let { existing ->
            if (binderConnector != null || existing.asBinder()?.isBinderAlive != false) {
                return existing
            }
        }
        return connectionMutex.withLock {
            serviceProxy?.let { existing ->
                if (binderConnector != null || existing.asBinder()?.isBinderAlive != false) {
                    return@withLock existing
                }
            }
            val customConnector = binderConnector
            if (customConnector != null) {
                val proxy = withTimeout(connectTimeoutMs) { customConnector() }
                synchronized(stateLock) {
                    serviceProxy = proxy
                }
                return@withLock proxy
            }
            bindPlatformService()
        }
    }

    private suspend fun bindPlatformService(): IAiRuntimeService {
        val context = checkNotNull(appContext) { "Context is required to bind AiRuntimeService" }
        val deferred = CompletableDeferred<IAiRuntimeService>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val proxy = IAiRuntimeService.Stub.asInterface(service)
                if (proxy == null) {
                    deferred.completeExceptionally(IllegalStateException("Null IAiRuntimeService binder"))
                    return
                }
                synchronized(stateLock) {
                    serviceProxy = proxy
                    linkedBinder = service
                }
                runCatching { service?.linkToDeath(deathRecipient, 0) }.getOrNull()
                deferred.complete(proxy)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                clearConnectionState(unbindFromContext = false)
            }

            override fun onBindingDied(name: ComponentName?) {
                clearConnectionState(unbindFromContext = true)
            }

            override fun onNullBinding(name: ComponentName?) {
                deferred.completeExceptionally(IllegalStateException("AiRuntimeService returned null binding"))
                clearConnectionState(unbindFromContext = true)
            }
        }

        val intent = Intent(context, AiRuntimeService::class.java)
        val bound = context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        if (!bound) {
            runCatching { context.unbindService(connection) }.getOrNull()
            error("Failed to bind AiRuntimeService in :ai process")
        }
        synchronized(stateLock) {
            activeConnection = connection
        }

        var connected = false
        return try {
            val proxy = withTimeout(connectTimeoutMs) { deferred.await() }
            connected = true
            proxy
        } finally {
            if (!connected) {
                clearConnectionState(unbindFromContext = true)
            }
        }
    }

    private fun clearConnectionState(unbindFromContext: Boolean) {
        val connectionToUnbind: ServiceConnection?
        val binderToUnlink: IBinder?
        synchronized(stateLock) {
            serviceProxy = null
            connectionToUnbind = if (unbindFromContext) activeConnection else null
            if (unbindFromContext) {
                activeConnection = null
            }
            binderToUnlink = linkedBinder
            linkedBinder = null
        }
        if (binderToUnlink != null) {
            runCatching { binderToUnlink.unlinkToDeath(deathRecipient, 0) }.getOrNull()
        }
        val context = appContext
        if (connectionToUnbind != null && context != null) {
            runCatching { context.unbindService(connectionToUnbind) }.getOrNull()
        }
    }

    companion object {
        private const val TAG = "AiRuntimeClient"
        const val DEFAULT_CONNECT_TIMEOUT_MS = 8_000L
        const val DEFAULT_SYNTHESIS_TIMEOUT_MS = 30_000L

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
