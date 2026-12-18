package com.dollchestra.aperire.ui.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoamCoverSpriteCacheTest {

    @Test
    fun pinnedEntriesAreNeverEvictedEvenWhenWorkingSetExceedsBudget() {
        val store = RoamPinnedLruStore<Long>(maxBytes = 1_000L) { it }
        val onScreen = (1L..50L).toSet()
        store.updatePinnedKeys(onScreen)

        for (id in onScreen) {
            store.put(id, 100L)
        }

        assertEquals(50, store.size)
        assertEquals(5_000L, store.totalBytes)
        for (id in onScreen) {
            assertNotNull("On-screen book $id must never be evicted", store.get(id))
        }
        assertFalse(store.hasPrefetchHeadroom())
    }

    @Test
    fun unpinnedEntriesAreTrimmedImmediatelyWhenViewportShrinks() {
        val store = RoamPinnedLruStore<Long>(maxBytes = 1_000L) { it }
        val zoomedOut = (1L..30L).toSet()
        store.updatePinnedKeys(zoomedOut)
        for (id in zoomedOut) {
            store.put(id, 100L)
        }
        assertEquals(30, store.size)

        val zoomedIn = (25L..30L).toSet()
        store.updatePinnedKeys(zoomedIn)

        assertEquals(10, store.size)
        assertEquals(1_000L, store.totalBytes)
        for (id in zoomedIn) {
            assertNotNull("Pinned book $id must remain cached", store.get(id))
        }
        for (id in 1L..20L) {
            assertNull("Oldest unpinned book $id should be evicted first", store.get(id))
        }
    }

    @Test
    fun unpinnedEvictionFollowsAccessOrderLruAndKeepsPinnedIntact() {
        val store = RoamPinnedLruStore<Long>(maxBytes = 300L) { it }
        store.updatePinnedKeys(setOf(1L))
        store.put(1L, 100L)
        store.put(2L, 100L)
        store.put(3L, 100L)

        // Touch key 2 so key 3 becomes the least recently used unpinned entry.
        assertEquals(100L, store.get(2L))

        store.put(4L, 100L)

        assertNotNull(store.get(1L))
        assertNotNull(store.get(2L))
        assertNull(store.get(3L))
        assertNotNull(store.get(4L))
        assertEquals(300L, store.totalBytes)
    }

    @Test
    fun overwritingSameKeyUpdatesByteAccountingAccurately() {
        val store = RoamPinnedLruStore<Long>(maxBytes = 500L) { it }
        store.put(1L, 120L)
        store.put(1L, 250L)

        assertEquals(1, store.size)
        assertEquals(250L, store.totalBytes)
        assertTrue(store.hasPrefetchHeadroom())
    }
}
