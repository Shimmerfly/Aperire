package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val HASH_GOLDEN_GAMMA: Long = 0x9E3779B97F4A7C15UL.toLong()
private const val HASH_SALT_A: Long = 0xBF58476D1CE4E5B9UL.toLong()
private const val HASH_SALT_B: Long = 0x94D049BB133111EBUL.toLong()
private const val HASH_SALT_C: Long = 0x517CC1B727220A95L
private const val HASH_SALT_D: Long = 0x243F6A8885A308D3L

private const val SERENDIPITY_MIN_DISTANCE = 2.4f
private const val SERENDIPITY_MAX_DISTANCE = 5.4f
private const val LARGE_LIBRARY_STRIDE_THRESHOLD = 4096
private const val LARGE_LIBRARY_STRIDE_WINDOW = 128
private const val MIN_ISLAND_LIBRARY_SIZE = 5
private const val RADIAL_ANCHOR_X = PseudoRandomRoamSpatialField.TILE_WIDTH * 0.5f
private const val RADIAL_ANCHOR_Y = PseudoRandomRoamSpatialField.TILE_HEIGHT * 0.5f
private const val ANCHOR_GRID_COL = 2
private const val ANCHOR_GRID_ROW = 1

enum class RoamScaleTier(
    val scale: Float,
    val maxTiltDegrees: Float,
    val jitterX: Float,
    val jitterY: Float,
) {
    Feature(scale = 1.12f, maxTiltDegrees = 1.6f, jitterX = 0.038f, jitterY = 0.042f),
    Standard(scale = 1.00f, maxTiltDegrees = 2.4f, jitterX = 0.048f, jitterY = 0.052f),
    Pocket(scale = 0.90f, maxTiltDegrees = 3.2f, jitterX = 0.056f, jitterY = 0.060f),
}

enum class RoamDepthLayer(
    val parallaxFactor: Float,
    val elevationTier: Int,
) {
    Far(parallaxFactor = 0.975f, elevationTier = 0),
    Mid(parallaxFactor = 1.00f, elevationTier = 1),
    Near(parallaxFactor = 1.025f, elevationTier = 2),
}

data class RoamBookSlot(
    val stableSlotKey: Long,
    val book: Book,
    val worldCenterX: Float,
    val worldCenterY: Float,
    val scaleTier: RoamScaleTier,
    val rotationDegrees: Float,
    val depthLayer: RoamDepthLayer,
)

/**
 * 漫游二维聚落聚类信号；[isUngrouped] 为 `true` 的零散书在各分组岛屿落位后自然填入岛间空隙。
 */
data class RoamBookBand(
    val key: String,
    val books: List<Book>,
    val isUngrouped: Boolean = false,
)

/**
 * 封面视觉主导 HSL 特征，供漫游「色相书墙」按色相与明度连续排布。
 *
 * [hueDegrees] 范围 `[0, 360)`，[saturation] 与 [lightness] 范围 `[0, 1]`。
 */
data class RoamCoverColor(
    val hueDegrees: Float,
    val saturation: Float,
    val lightness: Float,
) {
    val isChromatic: Boolean
        get() = saturation >= CHROMATIC_SATURATION_THRESHOLD &&
            lightness in CHROMATIC_MIN_LIGHTNESS..CHROMATIC_MAX_LIGHTNESS

    companion object {
        const val CHROMATIC_SATURATION_THRESHOLD = 0.12f
        const val CHROMATIC_MIN_LIGHTNESS = 0.08f
        const val CHROMATIC_MAX_LIGHTNESS = 0.94f
    }
}

data class RoamFieldConfig(
    val books: List<Book>,
    val bands: List<RoamBookBand> = emptyList(),
    val sortOrder: BookshelfSortOrder = BookshelfSortOrder.Random,
    val seed: Long = 0L,
    val arrangement: BookshelfRoamArrangement = BookshelfRoamArrangement.PseudoRandom,
    val canvasMode: BookshelfRoamCanvasMode = BookshelfRoamCanvasMode.Infinite,
    val coverColors: Map<Long, RoamCoverColor> = emptyMap(),
)

data class RoamWorldBounds(
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
) {
    val centerX: Float get() = (minX + maxX) * 0.5f
    val centerY: Float get() = (minY + maxY) * 0.5f
    val width: Float get() = (maxX - minX).coerceAtLeast(0f)
    val height: Float get() = (maxY - minY).coerceAtLeast(0f)
}

interface RoamSpatialField {
    val arrangement: BookshelfRoamArrangement
    val canvasMode: BookshelfRoamCanvasMode
    val bookCount: Int
    val worldBounds: RoamWorldBounds?

    fun queryVisibleSlots(
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
    ): List<RoamBookSlot>

    fun pickSerendipitySlot(
        cameraX: Float,
        cameraY: Float,
        excludeBookIds: Set<Long> = emptySet(),
        preferredBookIds: Set<Long> = emptySet(),
        randomSeed: Long = 0L,
    ): RoamBookSlot?
}

fun createRoamSpatialField(
    books: List<Book>,
    arrangement: BookshelfRoamArrangement = BookshelfRoamArrangement.PseudoRandom,
    seed: Long = 0L,
    canvasMode: BookshelfRoamCanvasMode = BookshelfRoamCanvasMode.Infinite,
): RoamSpatialField = createRoamSpatialField(
    RoamFieldConfig(
        books = books,
        sortOrder = BookshelfSortOrder.Random,
        seed = seed,
        arrangement = arrangement,
        canvasMode = canvasMode,
    )
)

fun createRoamSpatialField(config: RoamFieldConfig): RoamSpatialField {
    if (config.arrangement == BookshelfRoamArrangement.CoverHue) {
        return CoverHueRoamField(
            books = config.books,
            coverColors = config.coverColors,
            sortOrder = config.sortOrder,
            seed = config.seed,
            canvasMode = config.canvasMode,
        )
    }
    val nonEmptyBands = config.bands.filter { it.books.isNotEmpty() }
    val hasRealCluster = nonEmptyBands.any { !it.isUngrouped }
    val totalClusterBooks = nonEmptyBands.sumOf { it.books.size }
    if (config.canvasMode == BookshelfRoamCanvasMode.Finite) {
        return FiniteSalonRoamField(
            books = config.books,
            bands = if (hasRealCluster && totalClusterBooks >= MIN_ISLAND_LIBRARY_SIZE) nonEmptyBands else emptyList(),
            sortOrder = config.sortOrder,
            seed = config.seed,
            arrangement = config.arrangement,
        )
    }
    if (hasRealCluster && totalClusterBooks >= MIN_ISLAND_LIBRARY_SIZE) {
        return OrganicIslandRoamField(
            bands = nonEmptyBands,
            sortOrder = config.sortOrder,
            seed = config.seed,
            arrangement = config.arrangement,
        )
    }
    return when (config.sortOrder) {
        BookshelfSortOrder.Random -> PseudoRandomRoamSpatialField(
            books = config.books,
            seed = config.seed,
            arrangement = config.arrangement,
        )
        BookshelfSortOrder.Ascending,
        BookshelfSortOrder.Descending -> ConcentricRadialRoamField(
            books = config.books,
            seed = config.seed,
            arrangement = config.arrangement,
        )
    }
}

/**
 * Case 4：无分组 + 随机 — 基于 2D 最优最小距离斜晶格与单一全局 Feistel 双射的无限沙龙场。
 * 任意两本相同书籍在整个无限 2D 平面上的欧氏距离均不小于晶格最短非零向量。
 */
class PseudoRandomRoamSpatialField(
    private val books: List<Book>,
    private val seed: Long,
    override val arrangement: BookshelfRoamArrangement = BookshelfRoamArrangement.PseudoRandom,
) : RoamSpatialField {

    override val canvasMode: BookshelfRoamCanvasMode = BookshelfRoamCanvasMode.Infinite
    override val bookCount: Int get() = books.size
    override val worldBounds: RoamWorldBounds? = null

    private val optimalRowStride: Int = resolveOptimalLatticeStride(
        n = books.size,
        colPitch = COL_PITCH,
        rowPitch = ROW_PITCH,
    )

    override fun queryVisibleSlots(
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
    ): List<RoamBookSlot> = querySalonTileSlots(
        books = books,
        seed = seed,
        minX = minX,
        minY = minY,
        maxX = maxX,
        maxY = maxY,
        bookIndexAt = ::resolveBookIndex,
    )

    override fun pickSerendipitySlot(
        cameraX: Float,
        cameraY: Float,
        excludeBookIds: Set<Long>,
        preferredBookIds: Set<Long>,
        randomSeed: Long,
    ): RoamBookSlot? = pickSerendipityFromField(
        field = this,
        cameraX = cameraX,
        cameraY = cameraY,
        excludeBookIds = excludeBookIds,
        preferredBookIds = preferredBookIds,
        seed = seed,
        randomSeed = randomSeed,
    )

    private fun resolveBookIndex(tileX: Int, tileY: Int, slotIndex: Int): Int {
        val n = books.size
        if (n <= 1) return 0
        val col = slotIndex % GRID_COLS
        val row = slotIndex / GRID_COLS
        val globalCol = tileX.toLong() * GRID_COLS + col
        val globalRow = tileY.toLong() * GRID_ROWS + row
        val latticeValue = positiveMod(globalCol + globalRow * optimalRowStride.toLong(), n)
        return feistelPermute(latticeValue, n, seed)
    }

    companion object {
        const val GRID_COLS = 4
        const val GRID_ROWS = 3
        const val SLOTS_PER_TILE = GRID_COLS * GRID_ROWS
        const val TILE_WIDTH = 5.32f
        const val TILE_HEIGHT = 5.28f
        const val COVER_ASPECT_RATIO = 0.70f

        internal const val COL_PITCH = TILE_WIDTH / GRID_COLS
        internal const val ROW_PITCH = TILE_HEIGHT / GRID_ROWS
        internal const val MAX_SLOT_HALF_WIDTH = 0.72f
        internal const val MAX_SLOT_HALF_HEIGHT = 0.96f

        internal data class SlotTemplate(
            val baseX: Float,
            val baseY: Float,
            val scaleTier: RoamScaleTier,
            val depthLayer: RoamDepthLayer,
        )

        internal val COLUMN_STAGGER_Y = floatArrayOf(0.00f, 0.28f, -0.14f, 0.20f)

        internal val SLOT_TIERS = arrayOf(
            RoamScaleTier.Feature, RoamScaleTier.Pocket, RoamScaleTier.Standard, RoamScaleTier.Standard,
            RoamScaleTier.Pocket, RoamScaleTier.Standard, RoamScaleTier.Feature, RoamScaleTier.Pocket,
            RoamScaleTier.Standard, RoamScaleTier.Feature, RoamScaleTier.Pocket, RoamScaleTier.Standard,
        )

        internal val SLOT_DEPTHS = arrayOf(
            RoamDepthLayer.Near, RoamDepthLayer.Far, RoamDepthLayer.Mid, RoamDepthLayer.Far,
            RoamDepthLayer.Mid, RoamDepthLayer.Near, RoamDepthLayer.Near, RoamDepthLayer.Far,
            RoamDepthLayer.Far, RoamDepthLayer.Mid, RoamDepthLayer.Near, RoamDepthLayer.Mid,
        )

        internal val TILE_TEMPLATES: List<SlotTemplate> = List(SLOTS_PER_TILE) { index ->
            val col = index % GRID_COLS
            val row = index / GRID_COLS
            val baseX = (col + 0.5f) * COL_PITCH
            val baseY = (row + 0.5f) * ROW_PITCH + COLUMN_STAGGER_Y[col]
            SlotTemplate(
                baseX = baseX,
                baseY = baseY,
                scaleTier = SLOT_TIERS[index],
                depthLayer = SLOT_DEPTHS[index],
            )
        }
    }
}

/**
 * Case 1：无分组 + 升/降序 — 同心径向场。
 * 初始视口中心展示队首核心书目，向四方向漫游按排序名次由内向外渐进展开，外围无缝衔接最优抗贴邻晶格。
 */
internal class ConcentricRadialRoamField(
    private val books: List<Book>,
    private val seed: Long,
    override val arrangement: BookshelfRoamArrangement = BookshelfRoamArrangement.PseudoRandom,
) : RoamSpatialField {

    override val canvasMode: BookshelfRoamCanvasMode = BookshelfRoamCanvasMode.Infinite
    override val bookCount: Int get() = books.size
    override val worldBounds: RoamWorldBounds? = null

    private val optimalRowStride: Int = resolveOptimalLatticeStride(
        n = books.size,
        colPitch = PseudoRandomRoamSpatialField.COL_PITCH,
        rowPitch = PseudoRandomRoamSpatialField.ROW_PITCH,
    )

    private val coreTable: CoreRadialTable? = if (books.isEmpty()) {
        null
    } else {
        buildCoreRadialTable(
            n = books.size,
            optimalRowStride = optimalRowStride,
            seed = seed,
        )
    }

    override fun queryVisibleSlots(
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
    ): List<RoamBookSlot> = querySalonTileSlots(
        books = books,
        seed = seed,
        minX = minX,
        minY = minY,
        maxX = maxX,
        maxY = maxY,
        bookIndexAt = ::resolveBookIndex,
    )

    override fun pickSerendipitySlot(
        cameraX: Float,
        cameraY: Float,
        excludeBookIds: Set<Long>,
        preferredBookIds: Set<Long>,
        randomSeed: Long,
    ): RoamBookSlot? = pickSerendipityFromField(
        field = this,
        cameraX = cameraX,
        cameraY = cameraY,
        excludeBookIds = excludeBookIds,
        preferredBookIds = preferredBookIds,
        seed = seed,
        randomSeed = randomSeed,
    )

    private fun resolveBookIndex(tileX: Int, tileY: Int, slotIndex: Int): Int {
        val n = books.size
        if (n <= 1) return 0
        val col = tileX * PseudoRandomRoamSpatialField.GRID_COLS + (slotIndex % PseudoRandomRoamSpatialField.GRID_COLS)
        val row = tileY * PseudoRandomRoamSpatialField.GRID_ROWS + (slotIndex / PseudoRandomRoamSpatialField.GRID_COLS)
        val mapped = coreTable?.lookup(col, row) ?: -1
        if (mapped >= 0) return mapped
        val latticeValue = positiveMod(col.toLong() + row.toLong() * optimalRowStride.toLong(), n)
        return feistelPermute(latticeValue, n, seed)
    }

    private class CoreRadialTable(
        val minCol: Int,
        val minRow: Int,
        val width: Int,
        val height: Int,
        val indices: IntArray,
    ) {
        fun lookup(col: Int, row: Int): Int {
            val dx = col - minCol
            val dy = row - minRow
            if (dx !in 0 until width || dy !in 0 until height) return -1
            return indices[dy * width + dx]
        }
    }

    private companion object {
        private data class RadialCell(
            val col: Int,
            val row: Int,
            val distSq: Float,
            val angle: Float,
        )

        private fun buildCoreRadialTable(
            n: Int,
            optimalRowStride: Int,
            seed: Long,
        ): CoreRadialTable {
            val colPitch = PseudoRandomRoamSpatialField.COL_PITCH
            val rowPitch = PseudoRandomRoamSpatialField.ROW_PITCH
            val radiusWorld = sqrt(n.toFloat() * colPitch * rowPitch / Math.PI.toFloat())
            val radiusCols = ceil(radiusWorld / colPitch).toInt() + 2
            val radiusRows = ceil(radiusWorld / rowPitch).toInt() + 2

            val minCol = ANCHOR_GRID_COL - radiusCols - 1
            val maxCol = ANCHOR_GRID_COL + radiusCols + 1
            val minRow = ANCHOR_GRID_ROW - radiusRows - 1
            val maxRow = ANCHOR_GRID_ROW + radiusRows + 1
            val width = maxCol - minCol + 1
            val height = maxRow - minRow + 1

            val candidates = ArrayList<RadialCell>((2 * radiusCols + 1) * (2 * radiusRows + 1))
            for (r in (ANCHOR_GRID_ROW - radiusRows)..(ANCHOR_GRID_ROW + radiusRows)) {
                for (c in (ANCHOR_GRID_COL - radiusCols)..(ANCHOR_GRID_COL + radiusCols)) {
                    val worldX = (c + 0.5f) * colPitch
                    val colMod = positiveMod(c.toLong(), PseudoRandomRoamSpatialField.GRID_COLS)
                    val stagger = PseudoRandomRoamSpatialField.COLUMN_STAGGER_Y[colMod]
                    val worldY = (r + 0.5f) * rowPitch + stagger
                    val dx = worldX - RADIAL_ANCHOR_X
                    val dy = worldY - RADIAL_ANCHOR_Y
                    candidates.add(
                        RadialCell(
                            col = c,
                            row = r,
                            distSq = dx * dx + dy * dy,
                            angle = atan2(dy, dx),
                        )
                    )
                }
            }
            candidates.sortWith { a, b ->
                val dCmp = a.distSq.compareTo(b.distSq)
                if (dCmp != 0) dCmp else a.angle.compareTo(b.angle)
            }

            val indices = IntArray(width * height) { -1 }
            val count = min(n, candidates.size)
            for (rank in 0 until count) {
                val cell = candidates[rank]
                indices[(cell.row - minRow) * width + (cell.col - minCol)] = rank
            }

            val table = CoreRadialTable(
                minCol = minCol,
                minRow = minRow,
                width = width,
                height = height,
                indices = indices,
            )
            if (n >= 2) {
                fillCoreGuardRing(
                    table = table,
                    n = n,
                    optimalRowStride = optimalRowStride,
                    seed = seed,
                )
            }
            return table
        }

        private fun fillCoreGuardRing(
            table: CoreRadialTable,
            n: Int,
            optimalRowStride: Int,
            seed: Long,
        ) {
            val neighborIds = IntArray(8)
            val maxCol = table.minCol + table.width - 1
            val maxRow = table.minRow + table.height - 1
            for (r in table.minRow..maxRow) {
                for (c in table.minCol..maxCol) {
                    val pos = (r - table.minRow) * table.width + (c - table.minCol)
                    if (table.indices[pos] >= 0) continue
                    val neighborCount = collectCoreNeighbors(table, c, r, neighborIds)
                    if (neighborCount > 0) {
                        val baseLattice = positiveMod(c.toLong() + r.toLong() * optimalRowStride.toLong(), n)
                        val candidate = feistelPermute(baseLattice, n, seed)
                        table.indices[pos] = resolveNonCollidingIndex(candidate, n, neighborIds, neighborCount)
                    }
                }
            }
        }

        private fun collectCoreNeighbors(
            table: CoreRadialTable,
            col: Int,
            row: Int,
            out: IntArray,
        ): Int {
            var count = 0
            for (dr in -1..1) {
                for (dc in -1..1) {
                    if (dr != 0 || dc != 0) {
                        val nIdx = table.lookup(col + dc, row + dr)
                        if (nIdx >= 0) {
                            out[count++] = nIdx
                        }
                    }
                }
            }
            return count
        }

        private fun resolveNonCollidingIndex(
            candidate: Int,
            n: Int,
            neighborIds: IntArray,
            neighborCount: Int,
        ): Int {
            if (n < 5 || !containsInt(neighborIds, neighborCount, candidate)) return candidate
            for (step in 1 until n) {
                val alt = (candidate + step) % n
                if (!containsInt(neighborIds, neighborCount, alt)) return alt
            }
            return candidate
        }
    }
}

/**
 * Case 2 & Case 3：有分组 — 2D 无边界有机聚落岛屿场。
 * 在标准沙龙网格上构建无硬边界的 2D 周期环面，按紧凑 BFS 岛屿生长让同组书本自然抱团成簇；
 * 零文字、零切割线，外延经半周期砖墙错位无限平铺且保持 8 邻域抗贴邻。
 */
internal class OrganicIslandRoamField(
    bands: List<RoamBookBand>,
    sortOrder: BookshelfSortOrder,
    private val seed: Long,
    override val arrangement: BookshelfRoamArrangement = BookshelfRoamArrangement.PseudoRandom,
) : RoamSpatialField {

    private val books: List<Book>
    private val torusWidth: Int
    private val torusHeight: Int
    private val brickShiftX: Int
    private val shiftColOffset: Int
    private val shiftRowOffset: Int
    private val torusGrid: IntArray

    override val canvasMode: BookshelfRoamCanvasMode = BookshelfRoamCanvasMode.Infinite
    override val bookCount: Int get() = books.size
    override val worldBounds: RoamWorldBounds? = null

    init {
        val flatBooks = ArrayList<Book>()
        val realClusters = ArrayList<IntArray>()
        val looseIndices = ArrayList<Int>()
        for (band in bands) {
            val indices = IntArray(band.books.size)
            for (i in band.books.indices) {
                indices[i] = flatBooks.size
                flatBooks.add(band.books[i])
            }
            if (band.isUngrouped) {
                for (idx in indices) looseIndices.add(idx)
            } else {
                realClusters.add(indices)
            }
        }
        books = flatBooks

        val n = flatBooks.size
        val aspect = PseudoRandomRoamSpatialField.ROW_PITCH / PseudoRandomRoamSpatialField.COL_PITCH
        torusWidth = ceil(sqrt(n.toDouble() * aspect.toDouble())).toInt().coerceAtLeast(3)
        torusHeight = ceil(n.toDouble() / torusWidth.toDouble()).toInt().coerceAtLeast(3)
        brickShiftX = torusWidth / 2
        if (sortOrder == BookshelfSortOrder.Random) {
            shiftColOffset = positiveMod(mix64(seed xor HASH_SALT_A), torusWidth)
            shiftRowOffset = positiveMod(mix64(seed xor HASH_SALT_B), torusHeight)
        } else {
            shiftColOffset = 0
            shiftRowOffset = 0
        }

        val orderedClusters = orderClustersForGrowth(realClusters, sortOrder, seed)
        val orderedLoose = orderLooseBooksForGrowth(looseIndices, sortOrder, seed)
        torusGrid = buildOrganicIslandTorus(
            torusWidth = torusWidth,
            torusHeight = torusHeight,
            brickShiftX = brickShiftX,
            totalBooks = n,
            clusters = orderedClusters,
            looseBookIndices = orderedLoose,
            seed = seed,
        )
    }

    override fun queryVisibleSlots(
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
    ): List<RoamBookSlot> = querySalonTileSlots(
        books = books,
        seed = seed,
        minX = minX,
        minY = minY,
        maxX = maxX,
        maxY = maxY,
        bookIndexAt = ::resolveBookIndex,
    )

    override fun pickSerendipitySlot(
        cameraX: Float,
        cameraY: Float,
        excludeBookIds: Set<Long>,
        preferredBookIds: Set<Long>,
        randomSeed: Long,
    ): RoamBookSlot? = pickSerendipityFromField(
        field = this,
        cameraX = cameraX,
        cameraY = cameraY,
        excludeBookIds = excludeBookIds,
        preferredBookIds = preferredBookIds,
        seed = seed,
        randomSeed = randomSeed,
    )

    private fun resolveBookIndex(tileX: Int, tileY: Int, slotIndex: Int): Int {
        if (books.size <= 1) return 0
        val col = tileX * PseudoRandomRoamSpatialField.GRID_COLS + (slotIndex % PseudoRandomRoamSpatialField.GRID_COLS)
        val row = tileY * PseudoRandomRoamSpatialField.GRID_ROWS + (slotIndex / PseudoRandomRoamSpatialField.GRID_COLS)
        val relCol = col.toLong() - ANCHOR_GRID_COL + (torusWidth / 2) + shiftColOffset
        val relRow = row.toLong() - ANCHOR_GRID_ROW + (torusHeight / 2) + shiftRowOffset
        val cycleY = Math.floorDiv(relRow, torusHeight.toLong())
        val tx = positiveMod(relCol + cycleY * brickShiftX.toLong(), torusWidth)
        val ty = positiveMod(relRow, torusHeight)
        return torusGrid[ty * torusWidth + tx]
    }

    private companion object {
        private class FrontierNode(
            val cellIndex: Int,
            val distSq: Float,
            val tieBreaker: Int,
        ) : Comparable<FrontierNode> {
            override fun compareTo(other: FrontierNode): Int {
                val cmp = distSq.compareTo(other.distSq)
                return if (cmp != 0) cmp else tieBreaker.compareTo(other.tieBreaker)
            }
        }

        private val CARDINAL_DX = intArrayOf(1, -1, 0, 0)
        private val CARDINAL_DY = intArrayOf(0, 0, 1, -1)

        private fun orderClustersForGrowth(
            clusters: List<IntArray>,
            sortOrder: BookshelfSortOrder,
            seed: Long,
        ): List<IntArray> {
            if (sortOrder != BookshelfSortOrder.Random) return clusters
            val m = clusters.size
            return List(m) { pos ->
                val clusterIndex = feistelPermute(pos, m, seed xor HASH_SALT_C)
                val source = clusters[clusterIndex]
                val k = source.size
                if (k <= 1) {
                    source
                } else {
                    val clusterSeed = mix64(seed xor (clusterIndex.toLong() * HASH_GOLDEN_GAMMA))
                    IntArray(k) { i -> source[feistelPermute(i, k, clusterSeed)] }
                }
            }
        }

        private fun orderLooseBooksForGrowth(
            looseIndices: List<Int>,
            sortOrder: BookshelfSortOrder,
            seed: Long,
        ): IntArray {
            val k = looseIndices.size
            if (k == 0) return IntArray(0)
            if (sortOrder != BookshelfSortOrder.Random) return IntArray(k) { looseIndices[it] }
            val looseSeed = mix64(seed xor HASH_SALT_D)
            return IntArray(k) { i -> looseIndices[feistelPermute(i, k, looseSeed)] }
        }

        private fun buildOrganicIslandTorus(
            torusWidth: Int,
            torusHeight: Int,
            brickShiftX: Int,
            totalBooks: Int,
            clusters: List<IntArray>,
            looseBookIndices: IntArray,
            seed: Long,
        ): IntArray {
            val cellCount = torusWidth * torusHeight
            val grid = IntArray(cellCount) { -1 }
            val radialOrder = buildTorusRadialOrder(torusWidth, torusHeight)
            val anchorCursor = intArrayOf(0)
            val visitedStamp = IntArray(cellCount)
            var currentStamp = 0

            for (cluster in clusters) {
                currentStamp++
                growSingleIsland(
                    grid = grid,
                    torusWidth = torusWidth,
                    torusHeight = torusHeight,
                    brickShiftX = brickShiftX,
                    radialOrder = radialOrder,
                    anchorCursor = anchorCursor,
                    visitedStamp = visitedStamp,
                    stamp = currentStamp,
                    bookIndices = cluster,
                )
            }

            fillLooseBooks(grid, radialOrder, anchorCursor, looseBookIndices)
            fillRemainingTorusCells(
                grid = grid,
                torusWidth = torusWidth,
                torusHeight = torusHeight,
                brickShiftX = brickShiftX,
                totalBooks = totalBooks,
                seed = seed,
            )
            return grid
        }

        private fun buildTorusRadialOrder(width: Int, height: Int): IntArray {
            val centerX = width / 2
            val centerY = height / 2
            val colPitch = PseudoRandomRoamSpatialField.COL_PITCH
            val rowPitch = PseudoRandomRoamSpatialField.ROW_PITCH
            val cells = Array(width * height) { index ->
                val x = index % width
                val y = index / width
                val dx = (x - centerX).toFloat() * colPitch
                val dy = (y - centerY).toFloat() * rowPitch
                index to (dx * dx + dy * dy)
            }
            cells.sortWith { a, b ->
                val cmp = a.second.compareTo(b.second)
                if (cmp != 0) cmp else a.first.compareTo(b.first)
            }
            return IntArray(cells.size) { cells[it].first }
        }

        private fun growSingleIsland(
            grid: IntArray,
            torusWidth: Int,
            torusHeight: Int,
            brickShiftX: Int,
            radialOrder: IntArray,
            anchorCursor: IntArray,
            visitedStamp: IntArray,
            stamp: Int,
            bookIndices: IntArray,
        ) {
            var placed = 0
            val frontier = PriorityQueue<FrontierNode>()
            while (placed < bookIndices.size) {
                val anchor = nextFreeCell(grid, radialOrder, anchorCursor) ?: return
                val anchorX = anchor % torusWidth
                val anchorY = anchor / torusWidth
                frontier.clear()
                visitedStamp[anchor] = stamp
                frontier.add(FrontierNode(anchor, 0f, 0))

                while (placed < bookIndices.size && frontier.isNotEmpty()) {
                    val node = frontier.poll()
                    if (node != null && grid[node.cellIndex] < 0) {
                        grid[node.cellIndex] = bookIndices[placed++]
                        enqueueCardinalNeighbors(
                            grid = grid,
                            torusWidth = torusWidth,
                            torusHeight = torusHeight,
                            brickShiftX = brickShiftX,
                            cellIndex = node.cellIndex,
                            anchorX = anchorX,
                            anchorY = anchorY,
                            visitedStamp = visitedStamp,
                            stamp = stamp,
                            frontier = frontier,
                        )
                    }
                }
            }
        }

        private fun enqueueCardinalNeighbors(
            grid: IntArray,
            torusWidth: Int,
            torusHeight: Int,
            brickShiftX: Int,
            cellIndex: Int,
            anchorX: Int,
            anchorY: Int,
            visitedStamp: IntArray,
            stamp: Int,
            frontier: PriorityQueue<FrontierNode>,
        ) {
            val x = cellIndex % torusWidth
            val y = cellIndex / torusWidth
            for (dir in 0 until 4) {
                val neighbor = wrapBrickTorusCell(
                    x = x + CARDINAL_DX[dir],
                    y = y + CARDINAL_DY[dir],
                    torusWidth = torusWidth,
                    torusHeight = torusHeight,
                    brickShiftX = brickShiftX,
                )
                if (grid[neighbor] < 0 && visitedStamp[neighbor] != stamp) {
                    visitedStamp[neighbor] = stamp
                    val nx = neighbor % torusWidth
                    val ny = neighbor / torusWidth
                    val distSq = torusWorldDistSq(nx, ny, anchorX, anchorY, torusWidth, torusHeight)
                    frontier.add(FrontierNode(neighbor, distSq, dir))
                }
            }
        }

        private fun fillLooseBooks(
            grid: IntArray,
            radialOrder: IntArray,
            anchorCursor: IntArray,
            looseBookIndices: IntArray,
        ) {
            for (bookIndex in looseBookIndices) {
                val cell = nextFreeCell(grid, radialOrder, anchorCursor) ?: return
                grid[cell] = bookIndex
            }
        }

        private fun fillRemainingTorusCells(
            grid: IntArray,
            torusWidth: Int,
            torusHeight: Int,
            brickShiftX: Int,
            totalBooks: Int,
            seed: Long,
        ) {
            val neighborBooks = IntArray(8)
            var fallbackStep = 0
            for (cell in grid.indices) {
                if (grid[cell] >= 0) continue
                val x = cell % torusWidth
                val y = cell / torusWidth
                val neighborCount = collectBrickNeighbors(
                    grid = grid,
                    x = x,
                    y = y,
                    torusWidth = torusWidth,
                    torusHeight = torusHeight,
                    brickShiftX = brickShiftX,
                    out = neighborBooks,
                )
                val startCandidate = feistelPermute(fallbackStep % totalBooks, totalBooks, seed xor HASH_SALT_B)
                fallbackStep++
                var chosen = startCandidate
                for (offset in 0 until totalBooks) {
                    val candidate = (startCandidate + offset) % totalBooks
                    if (!containsInt(neighborBooks, neighborCount, candidate)) {
                        chosen = candidate
                        break
                    }
                }
                grid[cell] = chosen
            }
        }

        private fun collectBrickNeighbors(
            grid: IntArray,
            x: Int,
            y: Int,
            torusWidth: Int,
            torusHeight: Int,
            brickShiftX: Int,
            out: IntArray,
        ): Int {
            var count = 0
            for (dy in -1..1) {
                for (dx in -1..1) {
                    if (dx != 0 || dy != 0) {
                        val nCell = wrapBrickTorusCell(
                            x = x + dx,
                            y = y + dy,
                            torusWidth = torusWidth,
                            torusHeight = torusHeight,
                            brickShiftX = brickShiftX,
                        )
                        val bookIdx = grid[nCell]
                        if (bookIdx >= 0) {
                            out[count++] = bookIdx
                        }
                    }
                }
            }
            return count
        }

        private fun nextFreeCell(
            grid: IntArray,
            radialOrder: IntArray,
            cursor: IntArray,
        ): Int? {
            var idx = cursor[0]
            while (idx < radialOrder.size) {
                val cell = radialOrder[idx++]
                if (grid[cell] < 0) {
                    cursor[0] = idx
                    return cell
                }
            }
            cursor[0] = idx
            return null
        }

        private fun wrapBrickTorusCell(
            x: Int,
            y: Int,
            torusWidth: Int,
            torusHeight: Int,
            brickShiftX: Int,
        ): Int {
            val cycleY = Math.floorDiv(y, torusHeight)
            val tx = positiveMod(x.toLong() + cycleY.toLong() * brickShiftX.toLong(), torusWidth)
            val ty = positiveMod(y.toLong(), torusHeight)
            return ty * torusWidth + tx
        }

        private fun torusWorldDistSq(
            ax: Int,
            ay: Int,
            bx: Int,
            by: Int,
            width: Int,
            height: Int,
        ): Float {
            val rawDx = abs(ax - bx)
            val rawDy = abs(ay - by)
            val dx = min(rawDx, width - rawDx).toFloat() * PseudoRandomRoamSpatialField.COL_PITCH
            val dy = min(rawDy, height - rawDy).toFloat() * PseudoRandomRoamSpatialField.ROW_PITCH
            return dx * dx + dy * dy
        }
    }
}

/**
 * 有限画布漫游场：每本书严格只落位一次（零重复、零遗漏），复用沙龙错落晶格几何保证无旋转重叠。
 * - 有分组时采用非回卷 BFS 聚落生长，防止同一分组岛屿被画布边界截断；
 * - 无分组升/降序时由中心向外按排序名次径向展开；
 * - 无分组随机时经 Feistel 双射均匀铺满紧凑画布。
 */
internal class FiniteSalonRoamField(
    books: List<Book>,
    bands: List<RoamBookBand>,
    sortOrder: BookshelfSortOrder,
    private val seed: Long,
    override val arrangement: BookshelfRoamArrangement = BookshelfRoamArrangement.PseudoRandom,
) : RoamSpatialField {

    private val flatBooks: List<Book>
    private val layout: FiniteGridLayout
    private val minTileX: Int
    private val maxTileX: Int
    private val minTileY: Int
    private val maxTileY: Int

    override val canvasMode: BookshelfRoamCanvasMode = BookshelfRoamCanvasMode.Finite
    override val bookCount: Int get() = flatBooks.size
    override val worldBounds: RoamWorldBounds?

    init {
        val flattened = flattenFiniteInputs(books, bands)
        flatBooks = flattened.books
        layout = buildFiniteLayout(flattened, sortOrder, seed)
        if (layout.width > 0 && layout.height > 0) {
            minTileX = Math.floorDiv(layout.minCol, PseudoRandomRoamSpatialField.GRID_COLS)
            maxTileX = Math.floorDiv(layout.minCol + layout.width - 1, PseudoRandomRoamSpatialField.GRID_COLS)
            minTileY = Math.floorDiv(layout.minRow, PseudoRandomRoamSpatialField.GRID_ROWS)
            maxTileY = Math.floorDiv(layout.minRow + layout.height - 1, PseudoRandomRoamSpatialField.GRID_ROWS)
            worldBounds = computeWorldBounds()
        } else {
            minTileX = 0
            maxTileX = -1
            minTileY = 0
            maxTileY = -1
            worldBounds = null
        }
    }

    override fun queryVisibleSlots(
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
    ): List<RoamBookSlot> {
        if (flatBooks.isEmpty()) return emptyList()
        val padX = PseudoRandomRoamSpatialField.MAX_SLOT_HALF_WIDTH
        val padY = PseudoRandomRoamSpatialField.MAX_SLOT_HALF_HEIGHT
        val startTileX = max(minTileX, floor((minX - padX) / PseudoRandomRoamSpatialField.TILE_WIDTH).toInt())
        val endTileX = min(maxTileX, floor((maxX + padX) / PseudoRandomRoamSpatialField.TILE_WIDTH).toInt())
        val startTileY = max(minTileY, floor((minY - padY) / PseudoRandomRoamSpatialField.TILE_HEIGHT).toInt())
        val endTileY = min(maxTileY, floor((maxY + padY) / PseudoRandomRoamSpatialField.TILE_HEIGHT).toInt())
        if (startTileX > endTileX || startTileY > endTileY) return emptyList()

        val capacity = min(
            flatBooks.size,
            (endTileX - startTileX + 1) * (endTileY - startTileY + 1) * PseudoRandomRoamSpatialField.SLOTS_PER_TILE,
        )
        val result = ArrayList<RoamBookSlot>(capacity)
        for (tileY in startTileY..endTileY) {
            val tileOriginY = tileY * PseudoRandomRoamSpatialField.TILE_HEIGHT
            for (tileX in startTileX..endTileX) {
                appendTileSlots(
                    tileX = tileX,
                    tileY = tileY,
                    tileOriginX = tileX * PseudoRandomRoamSpatialField.TILE_WIDTH,
                    tileOriginY = tileOriginY,
                    minX = minX,
                    minY = minY,
                    maxX = maxX,
                    maxY = maxY,
                    padX = padX,
                    padY = padY,
                    out = result,
                )
            }
        }
        return result
    }

    @Suppress("LongParameterList")
    private fun appendTileSlots(
        tileX: Int,
        tileY: Int,
        tileOriginX: Float,
        tileOriginY: Float,
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
        padX: Float,
        padY: Float,
        out: MutableList<RoamBookSlot>,
    ) {
        for (slotIndex in PseudoRandomRoamSpatialField.TILE_TEMPLATES.indices) {
            val bookIndex = resolveBookIndex(tileX, tileY, slotIndex)
            val template = PseudoRandomRoamSpatialField.TILE_TEMPLATES[slotIndex]
            val passesCoarse = bookIndex >= 0 && isCoarseSlotInBounds(
                approxX = tileOriginX + template.baseX,
                approxY = tileOriginY + template.baseY,
                padX = padX + template.scaleTier.jitterX,
                padY = padY + template.scaleTier.jitterY,
                minX = minX,
                minY = minY,
                maxX = maxX,
                maxY = maxY,
            )
            if (!passesCoarse) continue
            val slot = buildGridSlot(
                tileX = tileX,
                tileY = tileY,
                tileOriginX = tileOriginX,
                tileOriginY = tileOriginY,
                slotIndex = slotIndex,
                seed = seed,
                book = flatBooks[bookIndex],
            )
            if (isSlotInBounds(slot, minX, minY, maxX, maxY)) {
                out.add(slot)
            }
        }
    }

    override fun pickSerendipitySlot(
        cameraX: Float,
        cameraY: Float,
        excludeBookIds: Set<Long>,
        preferredBookIds: Set<Long>,
        randomSeed: Long,
    ): RoamBookSlot? {
        val ringPick = pickSerendipityFromField(
            field = this,
            cameraX = cameraX,
            cameraY = cameraY,
            excludeBookIds = excludeBookIds,
            preferredBookIds = preferredBookIds,
            seed = seed,
            randomSeed = randomSeed,
        )
        if (ringPick != null) return ringPick
        val bounds = worldBounds ?: return null
        val allSlots = queryVisibleSlots(bounds.minX, bounds.minY, bounds.maxX, bounds.maxY)
        if (allSlots.isEmpty()) return null
        val nonExcluded = allSlots.filter { it.book.id !in excludeBookIds }.ifEmpty { allSlots }
        val pool = if (preferredBookIds.isNotEmpty()) {
            nonExcluded.filter { it.book.id in preferredBookIds }.ifEmpty { nonExcluded }
        } else {
            nonExcluded
        }
        val pickedIndex = positiveMod(mix64(seed xor randomSeed xor HASH_SALT_C), pool.size)
        return pool[pickedIndex]
    }

    private fun resolveBookIndex(tileX: Int, tileY: Int, slotIndex: Int): Int {
        val col = tileX * PseudoRandomRoamSpatialField.GRID_COLS + (slotIndex % PseudoRandomRoamSpatialField.GRID_COLS)
        val row = tileY * PseudoRandomRoamSpatialField.GRID_ROWS + (slotIndex / PseudoRandomRoamSpatialField.GRID_COLS)
        val gx = col - layout.minCol
        val gy = row - layout.minRow
        if (gx !in 0 until layout.width || gy !in 0 until layout.height) return -1
        return layout.grid[gy * layout.width + gx]
    }

    private fun computeWorldBounds(): RoamWorldBounds? {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var foundAny = false
        for (gy in 0 until layout.height) {
            val row = layout.minRow + gy
            val tileY = Math.floorDiv(row, PseudoRandomRoamSpatialField.GRID_ROWS)
            val localRow = positiveMod(row.toLong(), PseudoRandomRoamSpatialField.GRID_ROWS)
            val tileOriginY = tileY * PseudoRandomRoamSpatialField.TILE_HEIGHT
            for (gx in 0 until layout.width) {
                val bookIndex = layout.grid[gy * layout.width + gx]
                if (bookIndex < 0) continue
                val col = layout.minCol + gx
                val tileX = Math.floorDiv(col, PseudoRandomRoamSpatialField.GRID_COLS)
                val localCol = positiveMod(col.toLong(), PseudoRandomRoamSpatialField.GRID_COLS)
                val slotIndex = localRow * PseudoRandomRoamSpatialField.GRID_COLS + localCol
                val slot = buildGridSlot(
                    tileX = tileX,
                    tileY = tileY,
                    tileOriginX = tileX * PseudoRandomRoamSpatialField.TILE_WIDTH,
                    tileOriginY = tileOriginY,
                    slotIndex = slotIndex,
                    seed = seed,
                    book = flatBooks[bookIndex],
                )
                val halfW = slot.scaleTier.scale * 0.5f
                val halfH = (slot.scaleTier.scale / PseudoRandomRoamSpatialField.COVER_ASPECT_RATIO) * 0.5f
                minX = min(minX, slot.worldCenterX - halfW)
                maxX = max(maxX, slot.worldCenterX + halfW)
                minY = min(minY, slot.worldCenterY - halfH)
                maxY = max(maxY, slot.worldCenterY + halfH)
                foundAny = true
            }
        }
        return if (foundAny) RoamWorldBounds(minX = minX, minY = minY, maxX = maxX, maxY = maxY) else null
    }

    private companion object {
        private class FlattenedFiniteInputs(
            val books: List<Book>,
            val realClusters: List<IntArray>,
            val looseIndices: List<Int>,
        )

        private class FiniteGridLayout(
            val width: Int,
            val height: Int,
            val minCol: Int,
            val minRow: Int,
            val grid: IntArray,
        )

        private class FiniteFrontierNode(
            val cellIndex: Int,
            val distSq: Float,
            val tieBreaker: Int,
        ) : Comparable<FiniteFrontierNode> {
            override fun compareTo(other: FiniteFrontierNode): Int {
                val cmp = distSq.compareTo(other.distSq)
                return if (cmp != 0) cmp else tieBreaker.compareTo(other.tieBreaker)
            }
        }

        private val CARDINAL_DX = intArrayOf(1, -1, 0, 0)
        private val CARDINAL_DY = intArrayOf(0, 0, 1, -1)

        private fun flattenFiniteInputs(
            books: List<Book>,
            bands: List<RoamBookBand>,
        ): FlattenedFiniteInputs {
            if (bands.isEmpty()) {
                return FlattenedFiniteInputs(books = books, realClusters = emptyList(), looseIndices = emptyList())
            }
            val collected = ArrayList<Book>()
            val realClusters = ArrayList<IntArray>()
            val looseIndices = ArrayList<Int>()
            for (band in bands) {
                val indices = IntArray(band.books.size)
                for (i in band.books.indices) {
                    indices[i] = collected.size
                    collected.add(band.books[i])
                }
                if (band.isUngrouped) {
                    for (idx in indices) looseIndices.add(idx)
                } else {
                    realClusters.add(indices)
                }
            }
            return FlattenedFiniteInputs(books = collected, realClusters = realClusters, looseIndices = looseIndices)
        }

        private fun buildFiniteLayout(
            inputs: FlattenedFiniteInputs,
            sortOrder: BookshelfSortOrder,
            seed: Long,
        ): FiniteGridLayout {
            val n = inputs.books.size
            if (n == 0) {
                return FiniteGridLayout(
                    width = 0,
                    height = 0,
                    minCol = ANCHOR_GRID_COL,
                    minRow = ANCHOR_GRID_ROW,
                    grid = IntArray(0),
                )
            }
            val aspect = PseudoRandomRoamSpatialField.ROW_PITCH / PseudoRandomRoamSpatialField.COL_PITCH
            val width = sqrt(n.toDouble() * aspect.toDouble()).roundToInt().coerceAtLeast(1)
            val height = ceil(n.toDouble() / width.toDouble()).toInt().coerceAtLeast(1)
            val minCol = ANCHOR_GRID_COL - width / 2
            val minRow = ANCHOR_GRID_ROW - height / 2
            val radialOrder = buildFiniteRadialOrder(width, height, minCol, minRow)
            val grid = if (inputs.realClusters.isNotEmpty()) {
                buildFiniteIslandGrid(
                    width = width,
                    height = height,
                    radialOrder = radialOrder,
                    clusters = orderFiniteClusters(inputs.realClusters, sortOrder, seed),
                    looseIndices = orderFiniteLooseBooks(inputs.looseIndices, sortOrder, seed),
                )
            } else {
                buildFiniteFlatGrid(
                    cellCount = width * height,
                    radialOrder = radialOrder,
                    n = n,
                    isRandom = sortOrder == BookshelfSortOrder.Random,
                    seed = seed,
                )
            }
            return FiniteGridLayout(width = width, height = height, minCol = minCol, minRow = minRow, grid = grid)
        }

        private fun buildFiniteRadialOrder(
            width: Int,
            height: Int,
            minCol: Int,
            minRow: Int,
        ): IntArray {
            val colPitch = PseudoRandomRoamSpatialField.COL_PITCH
            val rowPitch = PseudoRandomRoamSpatialField.ROW_PITCH
            val centerX = (minCol + (width - 1) * 0.5f + 0.5f) * colPitch
            val centerY = (minRow + (height - 1) * 0.5f + 0.5f) * rowPitch
            val entries = Array(width * height) { index ->
                val gx = index % width
                val gy = index / width
                val col = minCol + gx
                val row = minRow + gy
                val colMod = positiveMod(col.toLong(), PseudoRandomRoamSpatialField.GRID_COLS)
                val wx = (col + 0.5f) * colPitch
                val wy = (row + 0.5f) * rowPitch + PseudoRandomRoamSpatialField.COLUMN_STAGGER_Y[colMod]
                val dx = wx - centerX
                val dy = wy - centerY
                Triple(index, dx * dx + dy * dy, atan2(dy, dx))
            }
            entries.sortWith { a, b ->
                val dCmp = a.second.compareTo(b.second)
                if (dCmp != 0) dCmp else a.third.compareTo(b.third)
            }
            return IntArray(entries.size) { entries[it].first }
        }

        private fun buildFiniteFlatGrid(
            cellCount: Int,
            radialOrder: IntArray,
            n: Int,
            isRandom: Boolean,
            seed: Long,
        ): IntArray {
            val grid = IntArray(cellCount) { -1 }
            for (rank in 0 until n) {
                grid[radialOrder[rank]] = if (isRandom) feistelPermute(rank, n, seed) else rank
            }
            return grid
        }

        private fun orderFiniteClusters(
            clusters: List<IntArray>,
            sortOrder: BookshelfSortOrder,
            seed: Long,
        ): List<IntArray> {
            if (sortOrder != BookshelfSortOrder.Random) return clusters
            val m = clusters.size
            return List(m) { pos ->
                val clusterIndex = feistelPermute(pos, m, seed xor HASH_SALT_C)
                val source = clusters[clusterIndex]
                val k = source.size
                if (k <= 1) {
                    source
                } else {
                    val clusterSeed = mix64(seed xor (clusterIndex.toLong() * HASH_GOLDEN_GAMMA))
                    IntArray(k) { i -> source[feistelPermute(i, k, clusterSeed)] }
                }
            }
        }

        private fun orderFiniteLooseBooks(
            looseIndices: List<Int>,
            sortOrder: BookshelfSortOrder,
            seed: Long,
        ): IntArray {
            val k = looseIndices.size
            if (k == 0) return IntArray(0)
            if (sortOrder != BookshelfSortOrder.Random) return IntArray(k) { looseIndices[it] }
            val looseSeed = mix64(seed xor HASH_SALT_D)
            return IntArray(k) { i -> looseIndices[feistelPermute(i, k, looseSeed)] }
        }

        private fun buildFiniteIslandGrid(
            width: Int,
            height: Int,
            radialOrder: IntArray,
            clusters: List<IntArray>,
            looseIndices: IntArray,
        ): IntArray {
            val cellCount = width * height
            val grid = IntArray(cellCount) { -1 }
            val anchorCursor = intArrayOf(0)
            val visitedStamp = IntArray(cellCount)
            var currentStamp = 0
            val frontier = PriorityQueue<FiniteFrontierNode>()

            for (cluster in clusters) {
                currentStamp++
                growBoundedIsland(
                    grid = grid,
                    width = width,
                    height = height,
                    radialOrder = radialOrder,
                    anchorCursor = anchorCursor,
                    visitedStamp = visitedStamp,
                    stamp = currentStamp,
                    bookIndices = cluster,
                    frontier = frontier,
                )
            }
            for (bookIndex in looseIndices) {
                val cell = nextBoundedFreeCell(grid, radialOrder, anchorCursor) ?: break
                grid[cell] = bookIndex
            }
            return grid
        }

        @Suppress("LongParameterList")
        private fun growBoundedIsland(
            grid: IntArray,
            width: Int,
            height: Int,
            radialOrder: IntArray,
            anchorCursor: IntArray,
            visitedStamp: IntArray,
            stamp: Int,
            bookIndices: IntArray,
            frontier: PriorityQueue<FiniteFrontierNode>,
        ) {
            var placed = 0
            while (placed < bookIndices.size) {
                val anchor = nextBoundedFreeCell(grid, radialOrder, anchorCursor) ?: return
                val anchorX = anchor % width
                val anchorY = anchor / width
                frontier.clear()
                visitedStamp[anchor] = stamp
                frontier.add(FiniteFrontierNode(anchor, 0f, 0))

                while (placed < bookIndices.size && frontier.isNotEmpty()) {
                    val node = frontier.poll()
                    if (node != null && grid[node.cellIndex] < 0) {
                        grid[node.cellIndex] = bookIndices[placed++]
                        enqueueBoundedNeighbors(
                            grid = grid,
                            width = width,
                            height = height,
                            cellIndex = node.cellIndex,
                            anchorX = anchorX,
                            anchorY = anchorY,
                            visitedStamp = visitedStamp,
                            stamp = stamp,
                            frontier = frontier,
                        )
                    }
                }
            }
        }

        @Suppress("LongParameterList")
        private fun enqueueBoundedNeighbors(
            grid: IntArray,
            width: Int,
            height: Int,
            cellIndex: Int,
            anchorX: Int,
            anchorY: Int,
            visitedStamp: IntArray,
            stamp: Int,
            frontier: PriorityQueue<FiniteFrontierNode>,
        ) {
            val x = cellIndex % width
            val y = cellIndex / width
            for (dir in 0 until 4) {
                val nx = x + CARDINAL_DX[dir]
                val ny = y + CARDINAL_DY[dir]
                if (nx !in 0 until width || ny !in 0 until height) continue
                val neighbor = ny * width + nx
                if (grid[neighbor] < 0 && visitedStamp[neighbor] != stamp) {
                    visitedStamp[neighbor] = stamp
                    val dx = (nx - anchorX).toFloat() * PseudoRandomRoamSpatialField.COL_PITCH
                    val dy = (ny - anchorY).toFloat() * PseudoRandomRoamSpatialField.ROW_PITCH
                    frontier.add(FiniteFrontierNode(neighbor, dx * dx + dy * dy, dir))
                }
            }
        }

        private fun nextBoundedFreeCell(
            grid: IntArray,
            radialOrder: IntArray,
            cursor: IntArray,
        ): Int? {
            var idx = cursor[0]
            while (idx < radialOrder.size) {
                val cell = radialOrder[idx++]
                if (grid[cell] < 0) {
                    cursor[0] = idx
                    return cell
                }
            }
            cursor[0] = idx
            return null
        }
    }
}

/**
 * 色相书墙漫游场：水平轴展开连续色相环（360° 与 0° 自然衔接），垂直轴按明度由亮至暗渐变，
 * 无彩色（黑白灰）归入谱尾素色过渡区，避免打断彩虹色谱连续性。
 */
internal class CoverHueRoamField(
    books: List<Book>,
    coverColors: Map<Long, RoamCoverColor>,
    sortOrder: BookshelfSortOrder,
    private val seed: Long,
    override val canvasMode: BookshelfRoamCanvasMode,
) : RoamSpatialField {

    override val arrangement: BookshelfRoamArrangement = BookshelfRoamArrangement.CoverHue
    override val bookCount: Int get() = orderedBooks.size

    private val orderedBooks: List<Book>
    private val gridWidth: Int
    private val gridHeight: Int
    private val minCol: Int
    private val minRow: Int
    private val grid: IntArray
    private val minTileX: Int
    private val maxTileX: Int
    private val minTileY: Int
    private val maxTileY: Int

    override val worldBounds: RoamWorldBounds?

    init {
        val built = buildHueMatrix(
            books = books,
            coverColors = coverColors,
            sortOrder = sortOrder,
            seed = seed,
            infiniteMode = canvasMode == BookshelfRoamCanvasMode.Infinite,
        )
        orderedBooks = built.books
        gridWidth = built.width
        gridHeight = built.height
        minCol = built.minCol
        minRow = built.minRow
        grid = built.grid
        if (canvasMode == BookshelfRoamCanvasMode.Finite && gridWidth > 0 && gridHeight > 0) {
            minTileX = Math.floorDiv(minCol, PseudoRandomRoamSpatialField.GRID_COLS)
            maxTileX = Math.floorDiv(minCol + gridWidth - 1, PseudoRandomRoamSpatialField.GRID_COLS)
            minTileY = Math.floorDiv(minRow, PseudoRandomRoamSpatialField.GRID_ROWS)
            maxTileY = Math.floorDiv(minRow + gridHeight - 1, PseudoRandomRoamSpatialField.GRID_ROWS)
            worldBounds = computeFiniteWorldBounds()
        } else {
            minTileX = 0
            maxTileX = -1
            minTileY = 0
            maxTileY = -1
            worldBounds = null
        }
    }

    override fun queryVisibleSlots(
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
    ): List<RoamBookSlot> {
        if (orderedBooks.isEmpty()) return emptyList()
        if (canvasMode == BookshelfRoamCanvasMode.Infinite) {
            return querySalonTileSlots(
                books = orderedBooks,
                seed = seed,
                minX = minX,
                minY = minY,
                maxX = maxX,
                maxY = maxY,
                bookIndexAt = ::resolveInfiniteBookIndex,
            )
        }
        val padX = PseudoRandomRoamSpatialField.MAX_SLOT_HALF_WIDTH
        val padY = PseudoRandomRoamSpatialField.MAX_SLOT_HALF_HEIGHT
        val startTileX = max(minTileX, floor((minX - padX) / PseudoRandomRoamSpatialField.TILE_WIDTH).toInt())
        val endTileX = min(maxTileX, floor((maxX + padX) / PseudoRandomRoamSpatialField.TILE_WIDTH).toInt())
        val startTileY = max(minTileY, floor((minY - padY) / PseudoRandomRoamSpatialField.TILE_HEIGHT).toInt())
        val endTileY = min(maxTileY, floor((maxY + padY) / PseudoRandomRoamSpatialField.TILE_HEIGHT).toInt())
        if (startTileX > endTileX || startTileY > endTileY) return emptyList()

        val capacity = min(
            orderedBooks.size,
            (endTileX - startTileX + 1) * (endTileY - startTileY + 1) * PseudoRandomRoamSpatialField.SLOTS_PER_TILE,
        )
        val result = ArrayList<RoamBookSlot>(capacity)
        for (tileY in startTileY..endTileY) {
            val tileOriginY = tileY * PseudoRandomRoamSpatialField.TILE_HEIGHT
            for (tileX in startTileX..endTileX) {
                appendFiniteTileSlots(
                    tileX = tileX,
                    tileY = tileY,
                    tileOriginX = tileX * PseudoRandomRoamSpatialField.TILE_WIDTH,
                    tileOriginY = tileOriginY,
                    minX = minX,
                    minY = minY,
                    maxX = maxX,
                    maxY = maxY,
                    padX = padX,
                    padY = padY,
                    out = result,
                )
            }
        }
        return result
    }

    @Suppress("LongParameterList")
    private fun appendFiniteTileSlots(
        tileX: Int,
        tileY: Int,
        tileOriginX: Float,
        tileOriginY: Float,
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
        padX: Float,
        padY: Float,
        out: MutableList<RoamBookSlot>,
    ) {
        for (slotIndex in PseudoRandomRoamSpatialField.TILE_TEMPLATES.indices) {
            val bookIndex = resolveFiniteBookIndex(tileX, tileY, slotIndex)
            val template = PseudoRandomRoamSpatialField.TILE_TEMPLATES[slotIndex]
            val passesCoarse = bookIndex >= 0 && isCoarseSlotInBounds(
                approxX = tileOriginX + template.baseX,
                approxY = tileOriginY + template.baseY,
                padX = padX + template.scaleTier.jitterX,
                padY = padY + template.scaleTier.jitterY,
                minX = minX,
                minY = minY,
                maxX = maxX,
                maxY = maxY,
            )
            if (!passesCoarse) continue
            val slot = buildGridSlot(
                tileX = tileX,
                tileY = tileY,
                tileOriginX = tileOriginX,
                tileOriginY = tileOriginY,
                slotIndex = slotIndex,
                seed = seed,
                book = orderedBooks[bookIndex],
            )
            if (isSlotInBounds(slot, minX, minY, maxX, maxY)) {
                out.add(slot)
            }
        }
    }

    override fun pickSerendipitySlot(
        cameraX: Float,
        cameraY: Float,
        excludeBookIds: Set<Long>,
        preferredBookIds: Set<Long>,
        randomSeed: Long,
    ): RoamBookSlot? {
        val ringPick = pickSerendipityFromField(
            field = this,
            cameraX = cameraX,
            cameraY = cameraY,
            excludeBookIds = excludeBookIds,
            preferredBookIds = preferredBookIds,
            seed = seed,
            randomSeed = randomSeed,
        )
        if (ringPick != null) return ringPick
        val bounds = worldBounds ?: return null
        val allSlots = queryVisibleSlots(bounds.minX, bounds.minY, bounds.maxX, bounds.maxY)
        if (allSlots.isEmpty()) return null
        val nonExcluded = allSlots.filter { it.book.id !in excludeBookIds }.ifEmpty { allSlots }
        val pool = if (preferredBookIds.isNotEmpty()) {
            nonExcluded.filter { it.book.id in preferredBookIds }.ifEmpty { nonExcluded }
        } else {
            nonExcluded
        }
        val pickedIndex = positiveMod(mix64(seed xor randomSeed xor HASH_SALT_C), pool.size)
        return pool[pickedIndex]
    }

    private fun resolveFiniteBookIndex(tileX: Int, tileY: Int, slotIndex: Int): Int {
        val col = tileX * PseudoRandomRoamSpatialField.GRID_COLS + (slotIndex % PseudoRandomRoamSpatialField.GRID_COLS)
        val row = tileY * PseudoRandomRoamSpatialField.GRID_ROWS + (slotIndex / PseudoRandomRoamSpatialField.GRID_COLS)
        val gx = col - minCol
        val gy = row - minRow
        if (gx !in 0 until gridWidth || gy !in 0 until gridHeight) return -1
        return grid[gy * gridWidth + gx]
    }

    private fun resolveInfiniteBookIndex(tileX: Int, tileY: Int, slotIndex: Int): Int {
        if (orderedBooks.size <= 1) return 0
        val col = tileX * PseudoRandomRoamSpatialField.GRID_COLS + (slotIndex % PseudoRandomRoamSpatialField.GRID_COLS)
        val row = tileY * PseudoRandomRoamSpatialField.GRID_ROWS + (slotIndex / PseudoRandomRoamSpatialField.GRID_COLS)
        val relCol = col.toLong() - minCol.toLong()
        val relRow = row.toLong() - minRow.toLong()
        val gx: Int
        val gy: Int
        if (gridHeight >= 3) {
            // 垂直方向按镜像三角波往返（亮接亮、暗接暗），避免同色列上下平铺出现明度断层。
            val periodY = (gridHeight - 1) * 2
            val phaseY = positiveMod(relRow, periodY)
            gy = if (phaseY < gridHeight) phaseY else periodY - phaseY
            gx = positiveMod(relCol, gridWidth)
        } else {
            val cycleY = Math.floorDiv(relRow, gridHeight.toLong())
            val shiftX = (gridWidth / 2).coerceAtLeast(1)
            gx = positiveMod(relCol + cycleY * shiftX.toLong(), gridWidth)
            gy = positiveMod(relRow, gridHeight)
        }
        val idx = grid[gy * gridWidth + gx]
        return if (idx >= 0) idx else positiveMod(relCol + relRow, orderedBooks.size)
    }

    private fun computeFiniteWorldBounds(): RoamWorldBounds? {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var foundAny = false
        for (gy in 0 until gridHeight) {
            val row = minRow + gy
            val tileY = Math.floorDiv(row, PseudoRandomRoamSpatialField.GRID_ROWS)
            val localRow = positiveMod(row.toLong(), PseudoRandomRoamSpatialField.GRID_ROWS)
            val tileOriginY = tileY * PseudoRandomRoamSpatialField.TILE_HEIGHT
            for (gx in 0 until gridWidth) {
                val bookIndex = grid[gy * gridWidth + gx]
                if (bookIndex < 0) continue
                val col = minCol + gx
                val tileX = Math.floorDiv(col, PseudoRandomRoamSpatialField.GRID_COLS)
                val localCol = positiveMod(col.toLong(), PseudoRandomRoamSpatialField.GRID_COLS)
                val slotIndex = localRow * PseudoRandomRoamSpatialField.GRID_COLS + localCol
                val slot = buildGridSlot(
                    tileX = tileX,
                    tileY = tileY,
                    tileOriginX = tileX * PseudoRandomRoamSpatialField.TILE_WIDTH,
                    tileOriginY = tileOriginY,
                    slotIndex = slotIndex,
                    seed = seed,
                    book = orderedBooks[bookIndex],
                )
                val halfW = slot.scaleTier.scale * 0.5f
                val halfH = (slot.scaleTier.scale / PseudoRandomRoamSpatialField.COVER_ASPECT_RATIO) * 0.5f
                minX = min(minX, slot.worldCenterX - halfW)
                maxX = max(maxX, slot.worldCenterX + halfW)
                minY = min(minY, slot.worldCenterY - halfH)
                maxY = max(maxY, slot.worldCenterY + halfH)
                foundAny = true
            }
        }
        return if (foundAny) RoamWorldBounds(minX = minX, minY = minY, maxX = maxX, maxY = maxY) else null
    }

    private companion object {
        private const val HUE_WALL_WIDTH_BIAS = 1.25

        private class HueMatrixLayout(
            val books: List<Book>,
            val width: Int,
            val height: Int,
            val minCol: Int,
            val minRow: Int,
            val grid: IntArray,
        )

        private class HueBookEntry(
            val book: Book,
            val isChromatic: Boolean,
            val primaryHue: Float,
            val saturation: Float,
            val lightness: Float,
        )

        private fun buildHueMatrix(
            books: List<Book>,
            coverColors: Map<Long, RoamCoverColor>,
            sortOrder: BookshelfSortOrder,
            seed: Long,
            infiniteMode: Boolean,
        ): HueMatrixLayout {
            val n = books.size
            if (n == 0) {
                return HueMatrixLayout(
                    books = emptyList(),
                    width = 0,
                    height = 0,
                    minCol = ANCHOR_GRID_COL,
                    minRow = ANCHOR_GRID_ROW,
                    grid = IntArray(0),
                )
            }

            val phaseShift = if (sortOrder == BookshelfSortOrder.Random) {
                val unit = ((mix64(seed xor HASH_SALT_A) ushr 40) and 0xFFFFFFL).toFloat() / 0xFFFFFFL.toFloat()
                unit * 360f
            } else {
                0f
            }
            val reverseHue = sortOrder == BookshelfSortOrder.Descending

            val entries = books.map { book ->
                val color = coverColors[book.id] ?: fallbackBookColor(book.id)
                val shiftedHue = ((color.hueDegrees + phaseShift) % 360f + 360f) % 360f
                val orderedHue = if (reverseHue) (360f - shiftedHue) % 360f else shiftedHue
                HueBookEntry(
                    book = book,
                    isChromatic = color.isChromatic,
                    primaryHue = orderedHue,
                    saturation = color.saturation,
                    lightness = color.lightness,
                )
            }.sortedWith { a, b ->
                val chromaCmp = b.isChromatic.compareTo(a.isChromatic)
                if (chromaCmp != 0) return@sortedWith chromaCmp
                if (a.isChromatic) {
                    val hueCmp = a.primaryHue.compareTo(b.primaryHue)
                    if (hueCmp != 0) return@sortedWith hueCmp
                    val lightCmp = b.lightness.compareTo(a.lightness)
                    if (lightCmp != 0) return@sortedWith lightCmp
                } else {
                    val lightCmp = b.lightness.compareTo(a.lightness)
                    if (lightCmp != 0) return@sortedWith lightCmp
                }
                a.book.id.compareTo(b.book.id)
            }

            val aspect = (PseudoRandomRoamSpatialField.ROW_PITCH / PseudoRandomRoamSpatialField.COL_PITCH).toDouble()
            val width = sqrt(n.toDouble() * aspect * HUE_WALL_WIDTH_BIAS)
                .roundToInt()
                .coerceIn(1, n)
            val height = ceil(n.toDouble() / width.toDouble()).toInt().coerceAtLeast(1)
            val minCol = ANCHOR_GRID_COL - width / 2
            val minRow = ANCHOR_GRID_ROW - height / 2

            val orderedBooks = ArrayList<Book>(n)
            val grid = IntArray(width * height) { -1 }

            // 将已按色相排好序的书籍均匀分配至各列，每列内再按明度从亮到暗纵向铺开。
            val baseColSize = n / width
            val extraCols = n % width
            var cursor = 0
            for (col in 0 until width) {
                val colCount = baseColSize + if (col < extraCols) 1 else 0
                val colSlice = entries.subList(cursor, cursor + colCount)
                    .sortedWith { a, b ->
                        val lightCmp = b.lightness.compareTo(a.lightness)
                        if (lightCmp != 0) return@sortedWith lightCmp
                        val satCmp = b.saturation.compareTo(a.saturation)
                        if (satCmp != 0) return@sortedWith satCmp
                        a.book.id.compareTo(b.book.id)
                    }
                cursor += colCount

                val rowOffset = (height - colCount) / 2
                for (i in colSlice.indices) {
                    val bookIndex = orderedBooks.size
                    orderedBooks.add(colSlice[i].book)
                    grid[(rowOffset + i) * width + col] = bookIndex
                }
            }

            if (infiniteMode && width * height > n) {
                fillInfiniteHueGaps(grid = grid, width = width, height = height)
            }

            return HueMatrixLayout(
                books = orderedBooks,
                width = width,
                height = height,
                minCol = minCol,
                minRow = minRow,
                grid = grid,
            )
        }

        private fun fillInfiniteHueGaps(
            grid: IntArray,
            width: Int,
            height: Int,
        ) {
            // 仅在末列存在少量空洞时，借用相邻列同高度（色相与明度均最接近）的书籍填平，避免无限画布出现断洞。
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val pos = y * width + x
                    if (grid[pos] >= 0) continue
                    val replacement = findNearestHueReplacement(grid, width, height, x, y)
                    if (replacement >= 0) {
                        grid[pos] = replacement
                    }
                }
            }
        }

        private fun findNearestHueReplacement(
            grid: IntArray,
            width: Int,
            height: Int,
            x: Int,
            y: Int,
        ): Int {
            for (dx in 1 until width) {
                val left = grid[y * width + positiveMod((x - dx).toLong(), width)]
                if (left >= 0) return left
                val right = grid[y * width + positiveMod((x + dx).toLong(), width)]
                if (right >= 0) return right
            }
            for (dy in 1 until height) {
                val up = grid[positiveMod((y - dy).toLong(), height) * width + x]
                if (up >= 0) return up
            }
            return -1
        }

        private fun fallbackBookColor(bookId: Long): RoamCoverColor {
            val h = mix64(bookId xor HASH_SALT_C)
            val hue = (((h ushr 40) and 0xFFFFFFL).toFloat() / 0xFFFFFFL.toFloat()) * 360f
            return RoamCoverColor(hueDegrees = hue, saturation = 0.45f, lightness = 0.55f)
        }
    }
}

private inline fun querySalonTileSlots(
    books: List<Book>,
    seed: Long,
    minX: Float,
    minY: Float,
    maxX: Float,
    maxY: Float,
    bookIndexAt: (tileX: Int, tileY: Int, slotIndex: Int) -> Int,
): List<RoamBookSlot> {
    if (books.isEmpty()) return emptyList()

    val padX = PseudoRandomRoamSpatialField.MAX_SLOT_HALF_WIDTH
    val padY = PseudoRandomRoamSpatialField.MAX_SLOT_HALF_HEIGHT
    val startTileX = floor((minX - padX) / PseudoRandomRoamSpatialField.TILE_WIDTH).toInt()
    val endTileX = floor((maxX + padX) / PseudoRandomRoamSpatialField.TILE_WIDTH).toInt()
    val startTileY = floor((minY - padY) / PseudoRandomRoamSpatialField.TILE_HEIGHT).toInt()
    val endTileY = floor((maxY + padY) / PseudoRandomRoamSpatialField.TILE_HEIGHT).toInt()

    val tileSpanX = (endTileX - startTileX + 1).coerceAtLeast(0)
    val tileSpanY = (endTileY - startTileY + 1).coerceAtLeast(0)
    val result = ArrayList<RoamBookSlot>(tileSpanX * tileSpanY * PseudoRandomRoamSpatialField.SLOTS_PER_TILE)

    for (tileY in startTileY..endTileY) {
        val tileOriginY = tileY * PseudoRandomRoamSpatialField.TILE_HEIGHT
        for (tileX in startTileX..endTileX) {
            val tileOriginX = tileX * PseudoRandomRoamSpatialField.TILE_WIDTH
            for (slotIndex in PseudoRandomRoamSpatialField.TILE_TEMPLATES.indices) {
                val template = PseudoRandomRoamSpatialField.TILE_TEMPLATES[slotIndex]
                if (!isCoarseSlotInBounds(
                        approxX = tileOriginX + template.baseX,
                        approxY = tileOriginY + template.baseY,
                        padX = padX + template.scaleTier.jitterX,
                        padY = padY + template.scaleTier.jitterY,
                        minX = minX,
                        minY = minY,
                        maxX = maxX,
                        maxY = maxY,
                    )
                ) {
                    continue
                }
                val slot = buildGridSlot(
                    tileX = tileX,
                    tileY = tileY,
                    tileOriginX = tileOriginX,
                    tileOriginY = tileOriginY,
                    slotIndex = slotIndex,
                    seed = seed,
                    book = books[bookIndexAt(tileX, tileY, slotIndex)],
                )
                if (isSlotInBounds(slot, minX, minY, maxX, maxY)) {
                    result.add(slot)
                }
            }
        }
    }
    return result
}

/**
 * 为周期为 [n] 的 2D 整数斜晶格 `L(col, row) = (col + row * stride) mod n` 寻找最优行步长，
 * 精确最大化最短非零晶格重复向量的 2D 欧氏距离；距离近似相等时优先互质步长以保证单列遍历全覆盖。
 */
internal fun resolveOptimalLatticeStride(
    n: Int,
    colPitch: Float = PseudoRandomRoamSpatialField.COL_PITCH,
    rowPitch: Float = PseudoRandomRoamSpatialField.ROW_PITCH,
): Int {
    if (n <= 2) return 1
    val maxCandidate = n / 2
    var bestStride = 1
    var bestDistSq = -1f
    var bestCoprime = false

    fun evaluateCandidate(stride: Int) {
        if (stride <= 0 || stride >= n) return
        val distSq = computeMinLatticeDistSq(
            n = n,
            stride = stride,
            colPitch = colPitch,
            rowPitch = rowPitch,
            pruneBelowSq = bestDistSq - 0.01f,
        )
        if (distSq < 0f) return
        val coprime = gcd(stride.toLong(), n.toLong()) == 1L
        val significantlyBetter = distSq > bestDistSq + 0.01f
        val tieBreakCoprime = abs(distSq - bestDistSq) <= 0.01f && coprime && !bestCoprime
        if (significantlyBetter || tieBreakCoprime) {
            bestDistSq = distSq
            bestStride = stride
            bestCoprime = coprime
        }
    }

    if (n <= LARGE_LIBRARY_STRIDE_THRESHOLD) {
        for (stride in 1..maxCandidate) {
            evaluateCandidate(stride)
        }
    } else {
        val aspectTarget = sqrt(n.toDouble() * rowPitch.toDouble() / colPitch.toDouble()).toInt()
        val low = max(1, aspectTarget - LARGE_LIBRARY_STRIDE_WINDOW)
        val high = min(maxCandidate, aspectTarget + LARGE_LIBRARY_STRIDE_WINDOW)
        for (stride in low..high) {
            evaluateCandidate(stride)
        }
        val goldenTarget = (n * 0.38196601125).toInt().coerceIn(1, maxCandidate)
        evaluateCandidate(goldenTarget)
    }

    return bestStride
}

private fun computeMinLatticeDistSq(
    n: Int,
    stride: Int,
    colPitch: Float,
    rowPitch: Float,
    pruneBelowSq: Float,
): Float {
    var minDistSq = (n.toFloat() * colPitch).let { it * it }
    if (pruneBelowSq > 0f && minDistSq < pruneBelowSq) return -1f
    val maxDr = min(n, ceil(sqrt(minDistSq.toDouble()) / rowPitch.toDouble()).toInt())
    var dr = 1
    while (dr <= maxDr) {
        val dy = dr.toFloat() * rowPitch
        val dySq = dy * dy
        if (dySq >= minDistSq) break
        val rem = positiveMod(-(dr.toLong() * stride.toLong()), n)
        val dc = min(rem, n - rem)
        val dx = dc.toFloat() * colPitch
        val distSq = dx * dx + dySq
        if (distSq < minDistSq) {
            minDistSq = distSq
            if (pruneBelowSq > 0f && minDistSq < pruneBelowSq) return -1f
        }
        dr++
    }
    return minDistSq
}

private fun buildGridSlot(
    tileX: Int,
    tileY: Int,
    tileOriginX: Float,
    tileOriginY: Float,
    slotIndex: Int,
    seed: Long,
    book: Book,
): RoamBookSlot {
    val template = PseudoRandomRoamSpatialField.TILE_TEMPLATES[slotIndex]
    val slotHash = hashSlot(seed, tileX, tileY, slotIndex)
    val jitterXNorm = signedUnitFloat(slotHash)
    val jitterYNorm = signedUnitFloat(mix64(slotHash xor HASH_GOLDEN_GAMMA))
    val tiltNorm = signedUnitFloat(mix64(slotHash xor HASH_SALT_A))

    val worldX = tileOriginX + template.baseX + jitterXNorm * template.scaleTier.jitterX
    val worldY = tileOriginY + template.baseY + jitterYNorm * template.scaleTier.jitterY
    val rotation = tiltNorm * template.scaleTier.maxTiltDegrees

    return RoamBookSlot(
        stableSlotKey = packSlotKey(tileX, tileY, slotIndex),
        book = book,
        worldCenterX = worldX,
        worldCenterY = worldY,
        scaleTier = template.scaleTier,
        rotationDegrees = rotation,
        depthLayer = template.depthLayer,
    )
}

@Suppress("LongParameterList")
private fun isCoarseSlotInBounds(
    approxX: Float,
    approxY: Float,
    padX: Float,
    padY: Float,
    minX: Float,
    minY: Float,
    maxX: Float,
    maxY: Float,
): Boolean {
    val inX = approxX + padX >= minX && approxX - padX <= maxX
    val inY = approxY + padY >= minY && approxY - padY <= maxY
    return inX && inY
}

private fun isSlotInBounds(
    slot: RoamBookSlot,
    minX: Float,
    minY: Float,
    maxX: Float,
    maxY: Float,
): Boolean {
    val padX = PseudoRandomRoamSpatialField.MAX_SLOT_HALF_WIDTH
    val padY = PseudoRandomRoamSpatialField.MAX_SLOT_HALF_HEIGHT
    return slot.worldCenterX + padX >= minX &&
        slot.worldCenterX - padX <= maxX &&
        slot.worldCenterY + padY >= minY &&
        slot.worldCenterY - padY <= maxY
}

private fun pickSerendipityFromField(
    field: RoamSpatialField,
    cameraX: Float,
    cameraY: Float,
    excludeBookIds: Set<Long>,
    preferredBookIds: Set<Long>,
    seed: Long,
    randomSeed: Long,
): RoamBookSlot? {
    if (field.bookCount <= 0) return null
    val radius = SERENDIPITY_MAX_DISTANCE
    val candidates = field.queryVisibleSlots(
        minX = cameraX - radius,
        minY = cameraY - radius,
        maxX = cameraX + radius,
        maxY = cameraY + radius,
    ).filter { slot ->
        val dist = hypot(slot.worldCenterX - cameraX, slot.worldCenterY - cameraY)
        dist in SERENDIPITY_MIN_DISTANCE..SERENDIPITY_MAX_DISTANCE
    }
    if (candidates.isEmpty()) return null

    val nonExcluded = candidates.filter { it.book.id !in excludeBookIds }.ifEmpty { candidates }
    val pool = if (preferredBookIds.isNotEmpty()) {
        nonExcluded.filter { it.book.id in preferredBookIds }.ifEmpty { nonExcluded }
    } else {
        nonExcluded
    }
    val pickedIndex = positiveMod(mix64(seed xor randomSeed xor HASH_SALT_C), pool.size)
    return pool[pickedIndex]
}

/**
 * 将整数二维瓦片坐标 `(x, y)` 双射映射到非负螺旋序号：`(0,0) -> 0`，逐圈向外展开。
 */
internal fun spiralTileOrdinal(x: Int, y: Int): Long {
    val xl = x.toLong()
    val yl = y.toLong()
    val ring = max(abs(xl), abs(yl))
    if (ring == 0L) return 0L
    val side = ring * 2L
    val innerCount = (side - 1L) * (side - 1L)
    val offsetOnRing = when {
        xl == ring && yl > -ring -> (yl + ring) - 1L
        yl == ring -> (side - 1L) + (ring - xl)
        xl == -ring -> (2L * side - 1L) + (ring - yl)
        else -> (3L * side - 1L) + (xl + ring)
    }
    return innerCount + offsetOnRing
}

/**
 * O(1) Cycle-Walking Feistel 双射置换，对任意 `n >= 1` 保证 `[0, n)` 内一一映射且无额外内存分配。
 */
internal fun feistelPermute(index: Int, n: Int, seed: Long): Int {
    if (n <= 1) return 0
    var bits = 32 - Integer.numberOfLeadingZeros(n - 1)
    if (bits % 2 != 0) bits += 1
    if (bits < 2) bits = 2
    val halfBits = bits / 2
    val halfMask = (1 shl halfBits) - 1

    var x = index
    do {
        var left = (x ushr halfBits) and halfMask
        var right = x and halfMask
        for (round in 0 until 4) {
            val roundKey = mix64(seed xor (round.toLong() * HASH_GOLDEN_GAMMA))
            val f = (mix64(right.toLong() xor roundKey).toInt()) and halfMask
            val nextLeft = right
            val nextRight = left xor f
            left = nextLeft
            right = nextRight
        }
        x = (left shl halfBits) or right
    } while (x >= n)
    return x
}

private fun containsInt(arr: IntArray, size: Int, target: Int): Boolean {
    for (i in 0 until size) {
        if (arr[i] == target) return true
    }
    return false
}

private fun gcd(a: Long, b: Long): Long {
    var x = abs(a)
    var y = abs(b)
    while (y != 0L) {
        val t = x % y
        x = y
        y = t
    }
    return x
}

private fun hashSlot(seed: Long, tileX: Int, tileY: Int, slotIndex: Int): Long {
    var h = seed xor HASH_SALT_D
    h = mix64(h xor (tileX.toLong() * HASH_GOLDEN_GAMMA))
    h = mix64(h xor (tileY.toLong() * HASH_SALT_A))
    return mix64(h xor (slotIndex.toLong() * HASH_SALT_B))
}

private fun packSlotKey(tileX: Int, tileY: Int, slotIndex: Int): Long {
    val xBits = (tileX.toLong() and 0xFFFFFFL) shl 32
    val yBits = (tileY.toLong() and 0xFFFFFFL) shl 8
    val sBits = slotIndex.toLong() and 0xFFL
    return xBits or yBits or sBits
}

private fun signedUnitFloat(hash: Long): Float {
    val mantissa = ((hash ushr 40) and 0xFFFFFFL).toFloat() / 0xFFFFFFL.toFloat()
    return mantissa * 2f - 1f
}

private fun positiveMod(value: Long, modulus: Int): Int {
    val rem = (value % modulus).toInt()
    return if (rem < 0) rem + modulus else rem
}

private fun mix64(zInput: Long): Long {
    var z = zInput
    z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
    z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
    return z xor (z ushr 31)
}
