package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfRoamFieldTest {

    private fun sampleBooks(count: Int): List<Book> = List(count) { idx ->
        Book(
            id = (idx + 1).toLong(),
            bookUuid = "uuid-${idx + 1}",
            title = "Book ${idx + 1}",
            author = "Author ${(idx % 7) + 1}",
        )
    }

    @Test
    fun `spiralTileOrdinal is a strict bijection around origin`() {
        val seen = HashSet<Long>()
        val radius = 6
        for (y in -radius..radius) {
            for (x in -radius..radius) {
                val ordinal = spiralTileOrdinal(x, y)
                assertTrue("Ordinal must be non-negative", ordinal >= 0L)
                assertTrue("Duplicate ordinal $ordinal at ($x, $y)", seen.add(ordinal))
            }
        }
        val expectedCount = (2 * radius + 1) * (2 * radius + 1)
        assertEquals(expectedCount, seen.size)
        assertEquals(0L, spiralTileOrdinal(0, 0))
        assertEquals((expectedCount - 1).toLong(), seen.max())
    }

    @Test
    fun `feistelPermute is a strict bijection for arbitrary library sizes`() {
        val sizes = listOf(1, 2, 3, 5, 11, 12, 13, 27, 64, 100, 317)
        for (n in sizes) {
            val mapped = (0 until n).map { feistelPermute(it, n, seed = 42L) }.toSet()
            assertEquals("Permutation must cover all $n indices", n, mapped.size)
            assertEquals(0, mapped.min())
            assertEquals(n - 1, mapped.max())
        }
    }

    @Test
    fun `pseudoRandom field covers every book in library without omissions`() {
        val books = sampleBooks(53)
        val field = createRoamSpatialField(books, seed = 1001L)
        // 53 books fit comfortably within the first 5 tiles (60 slots), which are inside [-1..1] x [-1..1] (9 tiles = 108 slots).
        val slots = field.queryVisibleSlots(
            minX = -PseudoRandomRoamSpatialField.TILE_WIDTH,
            minY = -PseudoRandomRoamSpatialField.TILE_HEIGHT,
            maxX = PseudoRandomRoamSpatialField.TILE_WIDTH * 2f,
            maxY = PseudoRandomRoamSpatialField.TILE_HEIGHT * 2f,
        )
        val coveredBookIds = slots.map { it.book.id }.toSet()
        assertEquals(books.map { it.id }.toSet(), coveredBookIds)
    }

    @Test
    fun `macro tile layout guarantees zero rotated bounding-box overlap across tile seams`() {
        val books = sampleBooks(40)
        for (seed in listOf(0L, 1L, 42L, 99999L, -123456789L)) {
            val field = createRoamSpatialField(books, seed = seed)
            val slots = field.queryVisibleSlots(
                minX = -PseudoRandomRoamSpatialField.TILE_WIDTH,
                minY = -PseudoRandomRoamSpatialField.TILE_HEIGHT,
                maxX = PseudoRandomRoamSpatialField.TILE_WIDTH * 2f,
                maxY = PseudoRandomRoamSpatialField.TILE_HEIGHT * 2f,
            )
            for (i in slots.indices) {
                val a = slots[i]
                val (aHalfW, aHalfH) = rotatedHalfExtents(a)
                for (j in i + 1 until slots.size) {
                    val b = slots[j]
                    val (bHalfW, bHalfH) = rotatedHalfExtents(b)
                    val gapX = abs(a.worldCenterX - b.worldCenterX) - (aHalfW + bHalfW)
                    val gapY = abs(a.worldCenterY - b.worldCenterY) - (aHalfH + bHalfH)
                    assertTrue(
                        "Overlap detected for seed=$seed between slot ${a.stableSlotKey} and ${b.stableSlotKey}: gapX=$gapX gapY=$gapY",
                        gapX >= 0.08f || gapY >= 0.08f,
                    )
                }
            }
        }
    }

    @Test
    fun `small library avoids immediate adjacent duplicates while tiling infinitely`() {
        val books = sampleBooks(4)
        val field = createRoamSpatialField(books, seed = 7L)
        val slots = field.queryVisibleSlots(-6f, -6f, 12f, 12f)
        assertTrue(slots.isNotEmpty())
        assertEquals(books.map { it.id }.toSet(), slots.map { it.book.id }.toSet())

        // Nearest neighbor of every slot in a 4-book library must be a different book.
        for (slot in slots) {
            val nearest = slots
                .filter { it.stableSlotKey != slot.stableSlotKey }
                .minByOrNull { hypot(it.worldCenterX - slot.worldCenterX, it.worldCenterY - slot.worldCenterY) }
            assertNotNull(nearest)
            assertNotEquals(
                "Nearest adjacent slot should not repeat same book in 4-book library",
                slot.book.id,
                nearest!!.book.id,
            )
        }
    }

    @Test
    fun `different seeds produce different placements and serendipity respects preferences`() {
        val books = sampleBooks(30)
        val fieldA = createRoamSpatialField(books, seed = 1L)
        val fieldB = createRoamSpatialField(books, seed = 2L)

        val slotsA = fieldA.queryVisibleSlots(0f, 0f, 6f, 6f).map { it.book.id }
        val slotsB = fieldB.queryVisibleSlots(0f, 0f, 6f, 6f).map { it.book.id }
        assertNotEquals(slotsA, slotsB)

        val preferred = setOf(5L, 12L, 19L, 25L)
        val picked = fieldA.pickSerendipitySlot(
            cameraX = 3f,
            cameraY = 3f,
            excludeBookIds = setOf(5L),
            preferredBookIds = preferred,
            randomSeed = 77L,
        )
        assertNotNull(picked)
        assertNotEquals(5L, picked!!.book.id)
        val dist = hypot(picked.worldCenterX - 3f, picked.worldCenterY - 3f)
        assertTrue("Serendipity distance should be in cinematic glide range, was $dist", dist in 2.3f..6.3f)
    }

    @Test
    fun `empty library returns empty slots and null serendipity`() {
        val field = createRoamSpatialField(emptyList(), seed = 0L)
        assertTrue(field.queryVisibleSlots(-10f, -10f, 10f, 10f).isEmpty())
        assertNull(field.pickSerendipitySlot(0f, 0f))
    }

    private fun rotatedHalfExtents(slot: RoamBookSlot): Pair<Float, Float> {
        val w = slot.scaleTier.scale
        val h = w / PseudoRandomRoamSpatialField.COVER_ASPECT_RATIO
        val rad = abs(slot.rotationDegrees) * (PI / 180.0)
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()
        val rotW = w * cosA + h * sinA
        val rotH = w * sinA + h * cosA
        return (rotW * 0.5f) to (rotH * 0.5f)
    }
}
