package com.dollchestra.aperire.data.extension.repo

import com.dollchestra.aperire.domain.extension.ExtensionAuthStatus
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

@Serializable
internal data class CachedExtensionAuthEntry(
    val status: ExtensionAuthStatus,
    val verifiedAtMs: Long,
)

internal class ExtensionAuthStateCache(
    initialEntries: Map<String, CachedExtensionAuthEntry> = emptyMap(),
    private val ttlMs: Long = DEFAULT_AUTH_CACHE_TTL_MS,
    private val clock: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val onPersist: (Map<String, CachedExtensionAuthEntry>) -> Unit = {},
) {
    companion object {
        const val DEFAULT_AUTH_CACHE_TTL_MS = 5 * 60 * 1_000L
    }

    private val lock = Any()
    private val entries = HashMap<String, CachedExtensionAuthEntry>(initialEntries)
    private val generations = HashMap<String, Long>()
    private val inFlight = ConcurrentHashMap<String, Deferred<ExtensionAuthStatus>>()

    private val _authStatuses = MutableStateFlow<Map<String, ExtensionAuthStatus>>(
        initialEntries.mapValues { it.value.status },
    )
    val authStatuses: StateFlow<Map<String, ExtensionAuthStatus>> = _authStatuses.asStateFlow()

    fun cachedStatus(extensionId: String): ExtensionAuthStatus? = synchronized(lock) {
        entries[extensionId]?.status
    }

    fun isFresh(extensionId: String): Boolean = synchronized(lock) {
        val entry = entries[extensionId] ?: return@synchronized false
        val age = clock() - entry.verifiedAtMs
        age in 0 until ttlMs
    }

    fun recordVerified(extensionId: String, status: ExtensionAuthStatus) {
        val snapshot = synchronized(lock) {
            bumpGenerationLocked(extensionId)
            inFlight.remove(extensionId)
            entries[extensionId] = CachedExtensionAuthEntry(
                status = status,
                verifiedAtMs = clock(),
            )
            publishLocked()
        }
        onPersist(snapshot)
    }

    fun recordSignedOut(extensionId: String) {
        recordVerified(extensionId, ExtensionAuthStatus(isLoggedIn = false))
    }

    fun remove(extensionId: String) {
        val snapshot = synchronized(lock) {
            bumpGenerationLocked(extensionId)
            inFlight.remove(extensionId)
            if (entries.remove(extensionId) == null) return
            publishLocked()
        }
        onPersist(snapshot)
    }

    fun retainInstalled(validExtensionIds: Set<String>) {
        val snapshot = synchronized(lock) {
            val removed = entries.keys.retainAll(validExtensionIds)
            if (!removed) return
            publishLocked()
        }
        onPersist(snapshot)
    }

    fun hydrateInitialEntries(loaded: Map<String, CachedExtensionAuthEntry>) {
        if (loaded.isEmpty()) return
        synchronized(lock) {
            var changed = false
            for ((id, entry) in loaded) {
                if (id !in generations && id !in entries) {
                    entries[id] = entry
                    changed = true
                }
            }
            if (changed) {
                publishLocked()
            }
        }
    }

    suspend fun coalesceCheck(
        extensionId: String,
        force: Boolean = false,
        verify: suspend () -> ExtensionAuthStatus,
    ): ExtensionAuthStatus {
        if (!force) {
            synchronized(lock) {
                val entry = entries[extensionId]
                if (entry != null && (clock() - entry.verifiedAtMs) in 0 until ttlMs) {
                    return entry.status
                }
            }
        }

        val deferred = synchronized(lock) {
            if (!force) {
                inFlight[extensionId]?.takeIf { it.isActive }?.let { return@synchronized it }
            }
            val startGeneration = generations[extensionId] ?: 0L
            // Run on the cache's supervised scope so a caller navigating away cannot cancel
            // a shared verification awaited by other screens.
            val started = scope.async {
                val status = verify()
                recordIfUnchanged(extensionId, startGeneration, status)
            }
            inFlight[extensionId] = started
            started.invokeOnCompletion {
                inFlight.remove(extensionId, started)
            }
            started
        }
        return deferred.await()
    }

    private fun recordIfUnchanged(
        extensionId: String,
        expectedGeneration: Long,
        status: ExtensionAuthStatus,
    ): ExtensionAuthStatus {
        var snapshotToPersist: Map<String, CachedExtensionAuthEntry>? = null
        val resolved = synchronized(lock) {
            val currentGeneration = generations[extensionId] ?: 0L
            if (currentGeneration != expectedGeneration) {
                return@synchronized entries[extensionId]?.status ?: status
            }
            generations[extensionId] = currentGeneration + 1L
            entries[extensionId] = CachedExtensionAuthEntry(
                status = status,
                verifiedAtMs = clock(),
            )
            snapshotToPersist = publishLocked()
            status
        }
        snapshotToPersist?.let(onPersist)
        return resolved
    }

    private fun bumpGenerationLocked(extensionId: String) {
        generations[extensionId] = (generations[extensionId] ?: 0L) + 1L
    }

    private fun publishLocked(): Map<String, CachedExtensionAuthEntry> {
        _authStatuses.value = entries.mapValues { it.value.status }
        return HashMap(entries)
    }
}
