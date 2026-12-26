package com.dollchestra.aperire.data.extension.repo

import com.dollchestra.aperire.domain.extension.ExtensionAuthStatus
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ExtensionAuthStateCacheTest {

    @Test
    fun `reuses cached auth within ttl and revalidates after expiry or force`() = runBlocking {
        val now = AtomicLong(1_000L)
        val verifyCalls = AtomicInteger(0)
        var lastPersisted: Map<String, CachedExtensionAuthEntry> = emptyMap()
        val cache = ExtensionAuthStateCache(
            ttlMs = 60_000L,
            clock = now::get,
            onPersist = { lastPersisted = it },
        )

        val first = cache.coalesceCheck("jp.kakuyomu") {
            verifyCalls.incrementAndGet()
            ExtensionAuthStatus(isLoggedIn = true, displayName = "oren")
        }
        assertEquals(ExtensionAuthStatus(isLoggedIn = true, displayName = "oren"), first)
        assertEquals(1, verifyCalls.get())
        assertEquals("oren", cache.authStatuses.value["jp.kakuyomu"]?.displayName)
        assertEquals(1_000L, lastPersisted["jp.kakuyomu"]?.verifiedAtMs)

        now.set(30_000L)
        val cached = cache.coalesceCheck("jp.kakuyomu") {
            verifyCalls.incrementAndGet()
            ExtensionAuthStatus(isLoggedIn = false)
        }
        assertEquals(first, cached)
        assertEquals(1, verifyCalls.get())

        val forced = cache.coalesceCheck("jp.kakuyomu", force = true) {
            verifyCalls.incrementAndGet()
            ExtensionAuthStatus(isLoggedIn = true, displayName = "oren-v2")
        }
        assertEquals("oren-v2", forced.displayName)
        assertEquals(2, verifyCalls.get())

        now.set(95_000L)
        val revalidated = cache.coalesceCheck("jp.kakuyomu") {
            verifyCalls.incrementAndGet()
            ExtensionAuthStatus(isLoggedIn = false)
        }
        assertFalse(revalidated.isLoggedIn)
        assertEquals(3, verifyCalls.get())
        assertFalse(cache.authStatuses.value["jp.kakuyomu"]?.isLoggedIn == true)
    }

    @Test
    fun `coalesces concurrent in-flight verifications into a single remote call`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<ExtensionAuthStatus>()
        val verifyCalls = AtomicInteger(0)
        val cache = ExtensionAuthStateCache(ttlMs = 60_000L)

        val jobs = (1..4).map {
            async {
                cache.coalesceCheck("jp.kakuyomu") {
                    verifyCalls.incrementAndGet()
                    started.complete(Unit)
                    gate.await()
                }
            }
        }
        started.await()
        val expected = ExtensionAuthStatus(isLoggedIn = true, displayName = "oren")
        gate.complete(expected)

        val results = jobs.awaitAll()
        assertEquals(1, verifyCalls.get())
        assertTrue(results.all { it == expected })
    }

    @Test
    fun `sign out during in-flight check prevents stale verification from restoring signed-in state`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<ExtensionAuthStatus>()
        val cache = ExtensionAuthStateCache(
            initialEntries = mapOf(
                "jp.kakuyomu" to CachedExtensionAuthEntry(
                    status = ExtensionAuthStatus(isLoggedIn = true, displayName = "oren"),
                    verifiedAtMs = 0L,
                )
            ),
            ttlMs = 1_000L,
            clock = { 10_000L },
        )

        val pending = async {
            cache.coalesceCheck("jp.kakuyomu") {
                started.complete(Unit)
                gate.await()
            }
        }
        started.await()

        cache.recordSignedOut("jp.kakuyomu")
        assertFalse(cache.cachedStatus("jp.kakuyomu")?.isLoggedIn == true)

        gate.complete(ExtensionAuthStatus(isLoggedIn = true, displayName = "stale-oren"))
        val resolved = pending.await()
        assertFalse(resolved.isLoggedIn)
        assertFalse(cache.authStatuses.value["jp.kakuyomu"]?.isLoggedIn == true)
    }

    @Test
    fun `transient verification failure preserves existing cached auth snapshot`() = runBlocking {
        val now = AtomicLong(100_000L)
        val cache = ExtensionAuthStateCache(
            initialEntries = mapOf(
                "jp.kakuyomu" to CachedExtensionAuthEntry(
                    status = ExtensionAuthStatus(isLoggedIn = true, displayName = "oren"),
                    verifiedAtMs = 0L,
                )
            ),
            ttlMs = 60_000L,
            clock = now::get,
        )

        try {
            cache.coalesceCheck("jp.kakuyomu") {
                throw IOException("offline")
            }
            fail("Expected IOException")
        } catch (_: IOException) {
            // Expected
        }

        assertEquals(
            ExtensionAuthStatus(isLoggedIn = true, displayName = "oren"),
            cache.cachedStatus("jp.kakuyomu"),
        )

        cache.remove("jp.kakuyomu")
        assertNull(cache.cachedStatus("jp.kakuyomu"))
        assertNull(cache.authStatuses.value["jp.kakuyomu"])
    }

    @Test
    fun `hydrateInitialEntries populates untouched ids without overwriting runtime mutations or persisting`() {
        val persistCalls = AtomicInteger(0)
        val cache = ExtensionAuthStateCache(
            ttlMs = 60_000L,
            clock = { 10_000L },
            onPersist = { persistCalls.incrementAndGet() },
        )

        cache.recordSignedOut("ext.mutated")
        assertEquals(1, persistCalls.get())

        cache.hydrateInitialEntries(
            mapOf(
                "ext.mutated" to CachedExtensionAuthEntry(
                    status = ExtensionAuthStatus(isLoggedIn = true, displayName = "stale"),
                    verifiedAtMs = 5_000L,
                ),
                "ext.loaded" to CachedExtensionAuthEntry(
                    status = ExtensionAuthStatus(isLoggedIn = true, displayName = "fresh"),
                    verifiedAtMs = 9_000L,
                ),
            )
        )

        assertEquals(1, persistCalls.get())
        assertFalse(cache.cachedStatus("ext.mutated")?.isLoggedIn == true)
        assertEquals("fresh", cache.cachedStatus("ext.loaded")?.displayName)
        assertEquals("fresh", cache.authStatuses.value["ext.loaded"]?.displayName)
    }
}
