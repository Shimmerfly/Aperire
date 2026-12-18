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
    fun `optimal lattice guarantees zero 8-neighbor duplicates for n ge 5 and zero 4x3 window duplicates for n ge 12`() {
        val testSizes = (2..60).toList() + listOf(100, 300)
        for (n in testSizes) {
            val books = sampleBooks(n)
            val field = createRoamSpatialField(
                RoamFieldConfig(
                    books = books,
                    sortOrder = BookshelfSortOrder.Random,
                    seed = 2026L + n,
                )
            )
            val slots = field.queryVisibleSlots(
                minX = -PseudoRandomRoamSpatialField.TILE_WIDTH,
                minY = -PseudoRandomRoamSpatialField.TILE_HEIGHT,
                maxX = PseudoRandomRoamSpatialField.TILE_WIDTH * 2f,
                maxY = PseudoRandomRoamSpatialField.TILE_HEIGHT * 2f,
            )
            val byGrid = mapSlotsToGrid(slots)
            assertNoAdjacentDuplicates(byGrid, n)
            if (n >= 12) {
                assertNoFourByThreeDuplicates(byGrid, n)
            }
        }
    }

    private fun mapSlotsToGrid(slots: List<RoamBookSlot>): Map<Pair<Int, Int>, Long> {
        val byGrid = HashMap<Pair<Int, Int>, Long>(slots.size)
        for (slot in slots) {
            val col = kotlin.math.floor(slot.worldCenterX / PseudoRandomRoamSpatialField.COL_PITCH).toInt()
            val stagger = PseudoRandomRoamSpatialField.COLUMN_STAGGER_Y[((col % 4) + 4) % 4]
            val row = kotlin.math.floor((slot.worldCenterY - stagger) / PseudoRandomRoamSpatialField.ROW_PITCH).toInt()
            byGrid[col to row] = slot.book.id
        }
        return byGrid
    }

    private fun assertNoAdjacentDuplicates(byGrid: Map<Pair<Int, Int>, Long>, n: Int) {
        for ((coord, bookId) in byGrid) {
            assertCellNeighborsDistinct(byGrid, coord.first, coord.second, bookId, n)
        }
    }

    private fun assertCellNeighborsDistinct(
        byGrid: Map<Pair<Int, Int>, Long>,
        col: Int,
        row: Int,
        bookId: Long,
        n: Int,
    ) {
        for (dr in -1..1) {
            for (dc in -1..1) {
                val isSelf = dc == 0 && dr == 0
                val skipDiagonal = dc != 0 && dr != 0 && n < 4
                if (!isSelf && !skipDiagonal) {
                    val neighborId = byGrid[(col + dc) to (row + dr)]
                    if (neighborId != null) {
                        assertNotEquals(
                            "Adjacent duplicate for n=$n at ($col,$row) and (${col + dc},${row + dr})",
                            bookId,
                            neighborId,
                        )
                    }
                }
            }
        }
    }

    private fun assertNoFourByThreeDuplicates(byGrid: Map<Pair<Int, Int>, Long>, n: Int) {
        for (startR in -2..3) {
            for (startC in -3..4) {
                assertWindowDistinct(byGrid, startC, startR, n)
            }
        }
    }

    private fun assertWindowDistinct(
        byGrid: Map<Pair<Int, Int>, Long>,
        startC: Int,
        startR: Int,
        n: Int,
    ) {
        val windowIds = HashSet<Long>(12)
        var count = 0
        for (dr in 0 until 3) {
            for (dc in 0 until 4) {
                val id = byGrid[(startC + dc) to (startR + dr)]
                if (id != null) {
                    count++
                    assertTrue(
                        "Duplicate book $id inside 4x3 window at ($startC,$startR) for n=$n",
                        windowIds.add(id),
                    )
                }
            }
        }
        assertEquals(12, count)
    }

    @Test
    fun `concentric radial field places top ranked books near center and radiates outward with zero overlap`() {
        val books = sampleBooks(36)
        val field = createRoamSpatialField(
            RoamFieldConfig(
                books = books,
                sortOrder = BookshelfSortOrder.Descending,
                seed = 77L,
            )
        )

        val slots = field.queryVisibleSlots(
            minX = -PseudoRandomRoamSpatialField.TILE_WIDTH,
            minY = -PseudoRandomRoamSpatialField.TILE_HEIGHT,
            maxX = PseudoRandomRoamSpatialField.TILE_WIDTH * 2f,
            maxY = PseudoRandomRoamSpatialField.TILE_HEIGHT * 2f,
        )
        val centerX = PseudoRandomRoamSpatialField.TILE_WIDTH * 0.5f
        val centerY = PseudoRandomRoamSpatialField.TILE_HEIGHT * 0.5f
        val nearestToCenter = slots.minByOrNull { hypot(it.worldCenterX - centerX, it.worldCenterY - centerY) }
        assertNotNull(nearestToCenter)
        assertEquals(books.first().id, nearestToCenter!!.book.id)

        // Top 6 ranked books should have smaller mean distance from center than the outer 12 books.
        val firstOccurrenceDist = HashMap<Long, Float>()
        for (slot in slots) {
            val d = hypot(slot.worldCenterX - centerX, slot.worldCenterY - centerY)
            val prev = firstOccurrenceDist[slot.book.id]
            if (prev == null || d < prev) firstOccurrenceDist[slot.book.id] = d
        }
        assertEquals(books.size, firstOccurrenceDist.size)
        val innerMean = books.take(6).map { firstOccurrenceDist[it.id]!! }.average()
        val outerMean = books.takeLast(12).map { firstOccurrenceDist[it.id]!! }.average()
        assertTrue("Expected innerMean ($innerMean) < outerMean ($outerMean)", innerMean < outerMean)

        assertNoRotatedOverlap(slots, context = "concentric-radial")
    }

    @Test
    fun `organic island field clusters same group books into 2D islands without boundaries or adjacent duplicates`() {
        val groupA = (1..9).map { id ->
            Book(id = id.toLong(), bookUuid = "uuid-$id", title = "A $id", author = "Author A")
        }
        val groupB = (101..109).map { id ->
            Book(id = id.toLong(), bookUuid = "uuid-$id", title = "B $id", author = "Author B")
        }
        val groupC = (201..206).map { id ->
            Book(id = id.toLong(), bookUuid = "uuid-$id", title = "C $id", author = "Author C")
        }
        val loose = (301..304).map { id ->
            Book(id = id.toLong(), bookUuid = "uuid-$id", title = "Loose $id")
        }
        val allBooks = groupA + groupB + groupC + loose
        val bands = listOf(
            RoamBookBand(key = "author_a", books = groupA),
            RoamBookBand(key = "author_b", books = groupB),
            RoamBookBand(key = "author_c", books = groupC),
            RoamBookBand(key = "ungrouped", books = loose, isUngrouped = true),
        )
        val groupAIds = groupA.map { it.id }.toSet()
        val groupBIds = groupB.map { it.id }.toSet()

        for (order in listOf(BookshelfSortOrder.Descending, BookshelfSortOrder.Random)) {
            val field = createRoamSpatialField(
                RoamFieldConfig(
                    books = allBooks,
                    bands = bands,
                    sortOrder = order,
                    seed = 55L,
                )
            )
            val slots = field.queryVisibleSlots(
                minX = -PseudoRandomRoamSpatialField.TILE_WIDTH,
                minY = -PseudoRandomRoamSpatialField.TILE_HEIGHT,
                maxX = PseudoRandomRoamSpatialField.TILE_WIDTH * 2f,
                maxY = PseudoRandomRoamSpatialField.TILE_HEIGHT * 2f,
            )
            assertTrue(allBooks.all { b -> slots.any { it.book.id == b.id } })
            assertNoRotatedOverlap(slots, context = "organic-island-$order")

            val byGrid = mapSlotsToGrid(slots)
            assertNoAdjacentDuplicates(byGrid, allBooks.size)

            // Same-group books must sit much closer to each other than to books of another group.
            val groupASlots = slots.filter { it.book.id in groupAIds }
            val groupBSlots = slots.filter { it.book.id in groupBIds }
            val intraNearestMean = groupASlots.map { a ->
                groupASlots.filter { it.book.id != a.book.id }
                    .minOf { other -> hypot(a.worldCenterX - other.worldCenterX, a.worldCenterY - other.worldCenterY) }
            }.average()
            val interNearestMean = groupASlots.map { a ->
                groupBSlots.minOf { other ->
                    hypot(a.worldCenterX - other.worldCenterX, a.worldCenterY - other.worldCenterY)
                }
            }.average()
            assertTrue(
                "Expected intra-cluster nearest distance ($intraNearestMean) < inter-cluster ($interNearestMean)",
                intraNearestMean < interNearestMean,
            )
        }
    }

    @Test
    fun `empty library returns empty slots and null serendipity`() {
        val field = createRoamSpatialField(emptyList(), seed = 0L)
        assertTrue(field.queryVisibleSlots(-10f, -10f, 10f, 10f).isEmpty())
        assertNull(field.pickSerendipitySlot(0f, 0f))
    }

    private fun assertNoRotatedOverlap(slots: List<RoamBookSlot>, context: String) {
        for (i in slots.indices) {
            val a = slots[i]
            val (aHalfW, aHalfH) = rotatedHalfExtents(a)
            for (j in i + 1 until slots.size) {
                val b = slots[j]
                val (bHalfW, bHalfH) = rotatedHalfExtents(b)
                val gapX = abs(a.worldCenterX - b.worldCenterX) - (aHalfW + bHalfW)
                val gapY = abs(a.worldCenterY - b.worldCenterY) - (aHalfH + bHalfH)
                assertTrue(
                    "Overlap detected in $context between slot ${a.stableSlotKey} and ${b.stableSlotKey}: gapX=$gapX gapY=$gapY",
                    gapX >= 0.08f || gapY >= 0.08f,
                )
            }
        }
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
