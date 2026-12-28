package com.dollchestra.aperire.data.extension.runtime

import com.dollchestra.aperire.domain.extension.ExtensionAuthRequiredException
import com.dollchestra.aperire.domain.extension.ExtensionException
import com.dollchestra.aperire.domain.extension.ExtensionManifest
import com.dollchestra.aperire.domain.extension.ExtensionRuntimeException
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import uniffi.aperire_core.AperireFfiException
import uniffi.aperire_core.FfiExtensionHostBridge
import uniffi.aperire_core.RustExtensionJsRuntime

interface ExtensionKvStorage {
    fun get(key: String): String?
    fun set(key: String, value: String?)
}

class InMemoryExtensionKvStorage : ExtensionKvStorage {
    private val map = LinkedHashMap<String, String>()
    override fun get(key: String): String? = synchronized(map) { map[key] }
    override fun set(key: String, value: String?) {
        synchronized(map) {
            if (value == null) map.remove(key) else map[key] = value
        }
    }
}

class ExtensionJsRuntime(
    val manifest: ExtensionManifest,
    private val scriptSource: String,
    private val httpBridge: ExtensionHttpBridge,
    @Suppress("UNUSED_PARAMETER")
    private val htmlBridge: ExtensionHtmlBridge = ExtensionHtmlBridge(),
    private val storage: ExtensionKvStorage = InMemoryExtensionKvStorage(),
    private val settings: ExtensionSettingsAccessor = InMemoryExtensionSettingsAccessor(),
    private val onLog: (level: String, message: String) -> Unit = { _, _ -> },
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val executionTimeoutMs: Long = DEFAULT_EXECUTION_TIMEOUT_MS,
) : Closeable {

    companion object {
        const val DEFAULT_EXECUTION_TIMEOUT_MS = 30_000L
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = false
    }

    private val mutex = Mutex()
    private val lastBridgeError = AtomicReference<Throwable?>(null)
    private var rustRuntime: RustExtensionJsRuntime? = null
    private var closed = false

    suspend fun <T> dispatch(
        method: String,
        payloadJson: String = "{}",
        deserializer: DeserializationStrategy<T>,
    ): T {
        val raw = dispatchRaw(method, payloadJson)
        return try {
            json.decodeFromString(deserializer, raw)
        } catch (e: SerializationException) {
            val msg = "Extension '${manifest.id}' returned invalid payload for '$method': ${e.message}"
            onLog("error", msg)
            throw ExtensionRuntimeException(msg, e)
        } catch (e: IllegalArgumentException) {
            val msg = "Extension '${manifest.id}' returned invalid payload for '$method': ${e.message}"
            onLog("error", msg)
            throw ExtensionRuntimeException(msg, e)
        }
    }

    suspend fun dispatchRaw(method: String, payloadJson: String = "{}"): String =
        withContext(dispatcher) {
            mutex.withLock {
                check(!closed) { "ExtensionJsRuntime for '${manifest.id}' is already closed" }
                val engine = ensureEngineLocked()
                lastBridgeError.set(null)
                val job = currentCoroutineContext()[Job]
                val cancelHandle = job?.invokeOnCompletion { cause ->
                    if (cause is CancellationException) {
                        engine.cancelActive()
                    }
                }
                try {
                    runCatching {
                        engine.dispatchRaw(
                            method = method,
                            payloadJson = payloadJson,
                            timeoutMs = executionTimeoutMs.coerceAtLeast(1L).toULong(),
                        )
                    }.getOrElse { error ->
                        val mapped = mapDispatchError(method, error)
                        if (mapped !is CancellationException && mapped !is ExtensionAuthRequiredException) {
                            onLog("error", mapped.message ?: mapped.toString())
                        }
                        throw mapped
                    }
                } finally {
                    cancelHandle?.dispose()
                    lastBridgeError.set(null)
                }
            }
        }

    private fun mapDispatchError(method: String, error: Throwable): Throwable {
        if (error is CancellationException) return error
        if (error is AperireFfiException.Cancelled) return CancellationException("Extension dispatch cancelled")
        val message = error.message.orEmpty()
        if (message.contains("AUTH_REQUIRED")) return ExtensionAuthRequiredException(manifest.id)
        val bridged = lastBridgeError.get()
        if (bridged is ExtensionException || bridged is IOException) return bridged
        if (error is ExtensionException || error is IOException) return error
        return ExtensionRuntimeException(
            "Extension '${manifest.id}' failed in '$method': $message",
            error,
        )
    }

    private fun ensureEngineLocked(): RustExtensionJsRuntime {
        rustRuntime?.let { return it }
        val hostBridge = object : FfiExtensionHostBridge {
            override fun fetchJson(requestJson: String): String {
                return runCatching {
                    val response = runBlocking { httpBridge.fetchJson(requestJson) }
                    lastBridgeError.set(null)
                    response
                }.getOrElse { e ->
                    if (e !is CancellationException) {
                        lastBridgeError.set(e)
                    }
                    throw AperireFfiException.Io(e.message ?: e.toString()).apply { initCause(e) }
                }
            }

            override fun storageGet(key: String): String? = storage.get(key)

            override fun storageSet(key: String, value: String?) {
                storage.set(key, value)
            }

            override fun getSetting(key: String): String? = settings.get(key)

            override fun getSettingsJson(): String = json.encodeToString(settings.getAll())

            override fun log(level: String, message: String) {
                onLog(level, message)
            }
        }

        val engine = runCatching {
            RustExtensionJsRuntime.create(
                extensionId = manifest.id,
                scriptSource = scriptSource,
                initTimeoutMs = executionTimeoutMs.coerceAtLeast(1L).toULong(),
                host = hostBridge,
            )
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            val msg = "Failed to initialize extension '${manifest.id}': ${error.message}"
            onLog("error", msg)
            throw ExtensionRuntimeException(msg, error)
        }
        rustRuntime = engine
        return engine
    }

    override fun close() {
        closed = true
        lastBridgeError.set(null)
        rustRuntime?.let { rt ->
            runCatching { rt.shutdown() }
            runCatching { rt.close() }
        }
        rustRuntime = null
    }
}
