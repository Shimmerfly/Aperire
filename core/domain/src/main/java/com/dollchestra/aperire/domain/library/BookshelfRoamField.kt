package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max

private const val HASH_GOLDEN_GAMMA: Long = 0x9E3779B97F4A7C15UL.toLong()
private const val HASH_SALT_A: Long = 0xBF58476D1CE4E5B9UL.toLong()
private const val HASH_SALT_B: Long = 0x94D049BB133111EBUL.toLong()
private const val HASH_SALT_C: Long = 0x517CC1B727220A95L
private const val HASH_SALT_D: Long = 0x243F6A8885A308D3L

/**
 * 漫游画布封面尺度分档，以标准书宽为 `1.0f` 逻辑世界单位。
 */
enum class RoamScaleTier(
    val scale: Float,
    val maxTiltDegrees: Float,
    val jitterX: Float,
    val jitterY: Float,
) {
    Feature(scale = 1.20f, maxTiltDegrees = 1.5f, jitterX = 0.08f, jitterY = 0.10f),
    Standard(scale = 1.00f, maxTiltDegrees = 2.5f, jitterX = 0.11f, jitterY = 0.13f),
    Pocket(scale = 0.82f, maxTiltDegrees = 3.6f, jitterX = 0.13f, jitterY = 0.16f),
}

/**
 * 2.5D 景深视差分层，控制相对相机移动倍率与投影层级。
 */
enum class RoamDepthLayer(
    val parallaxFactor: Float,
    val elevationTier: Int,
) {
    Far(parallaxFactor = 0.95f, elevationTier = 0),
    Mid(parallaxFactor = 1.00f, elevationTier = 1),
    Near(parallaxFactor = 1.05f, elevationTier = 2),
}

/**
 * 漫游二维无限世界中的单个书本槽位描述（所有坐标采用标准书宽归一化单位）。
 */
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
 * 书架漫游二维无限空间场抽象；不同排布算法（全覆盖伪随机 / 未来 AI 语义聚类）共用此渲染契约。
 */
interface RoamSpatialField {
    val arrangement: BookshelfRoamArrangement
    val bookCount: Int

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
): RoamSpatialField = when (arrangement) {
    BookshelfRoamArrangement.PseudoRandom -> PseudoRandomRoamSpatialField(books = books, seed = seed)
}

/**
 * 周期无缝沙龙宏瓦片 + 螺旋全覆盖洗牌桶：
 * - 任意方向漫游每经过 N 个槽位必完整覆盖全部 N 本书，杜绝冷宫书；
 * - 每个槽位限定在非均匀领地安全盒内做微倾与抖动，保证视觉散落却零重叠；
 * - 同一视口及跨瓦片接缝处做邻接排斥，小书库亦可无限顺滑漫游。
 */
class PseudoRandomRoamSpatialField(
    private val books: List<Book>,
    private val seed: Long,
) : RoamSpatialField {

    override val arrangement: BookshelfRoamArrangement = BookshelfRoamArrangement.PseudoRandom
    override val bookCount: Int get() = books.size

    override fun queryVisibleSlots(
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
    ): List<RoamBookSlot> {
        if (books.isEmpty()) return emptyList()

        val padX = MAX_SLOT_HALF_WIDTH
        val padY = MAX_SLOT_HALF_HEIGHT
        val startTileX = floor((minX - padX) / TILE_WIDTH).toInt()
        val endTileX = floor((maxX + padX) / TILE_WIDTH).toInt()
        val startTileY = floor((minY - padY) / TILE_HEIGHT).toInt()
        val endTileY = floor((maxY + padY) / TILE_HEIGHT).toInt()

        val tileSpanX = (endTileX - startTileX + 1).coerceAtLeast(0)
        val tileSpanY = (endTileY - startTileY + 1).coerceAtLeast(0)
        val result = ArrayList<RoamBookSlot>(tileSpanX * tileSpanY * SLOTS_PER_TILE)

        for (tileY in startTileY..endTileY) {
            val tileOriginY = tileY * TILE_HEIGHT
            for (tileX in startTileX..endTileX) {
                val tileOriginX = tileX * TILE_WIDTH
                val tileOrdinal = spiralTileOrdinal(tileX, tileY)
                for (slotIndex in TILE_TEMPLATES.indices) {
                    val slot = buildSlot(
                        tileX = tileX,
                        tileY = tileY,
                        tileOrdinal = tileOrdinal,
                        tileOriginX = tileOriginX,
                        tileOriginY = tileOriginY,
                        slotIndex = slotIndex,
                    )
                    val inBoundsX = slot.worldCenterX + padX >= minX && slot.worldCenterX - padX <= maxX
                    val inBoundsY = slot.worldCenterY + padY >= minY && slot.worldCenterY - padY <= maxY
                    if (inBoundsX && inBoundsY) {
                        result.add(slot)
                    }
                }
            }
        }
        return result
    }

    override fun pickSerendipitySlot(
        cameraX: Float,
        cameraY: Float,
        excludeBookIds: Set<Long>,
        preferredBookIds: Set<Long>,
        randomSeed: Long,
    ): RoamBookSlot? {
        if (books.isEmpty()) return null

        val radius = SERENDIPITY_MAX_DISTANCE
        val candidates = queryVisibleSlots(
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

    private fun buildSlot(
        tileX: Int,
        tileY: Int,
        tileOrdinal: Long,
        tileOriginX: Float,
        tileOriginY: Float,
        slotIndex: Int,
    ): RoamBookSlot {
        val template = TILE_TEMPLATES[slotIndex]
        val slotHash = hashSlot(seed, tileX, tileY, slotIndex)
        val jitterXNorm = signedUnitFloat(slotHash)
        val jitterYNorm = signedUnitFloat(mix64(slotHash xor HASH_GOLDEN_GAMMA))
        val tiltNorm = signedUnitFloat(mix64(slotHash xor HASH_SALT_A))

        val worldX = tileOriginX + template.baseX + jitterXNorm * template.scaleTier.jitterX
        val worldY = tileOriginY + template.baseY + jitterYNorm * template.scaleTier.jitterY
        val rotation = tiltNorm * template.scaleTier.maxTiltDegrees
        val bookIndex = resolveBookIndex(
            tileX = tileX,
            tileY = tileY,
            tileOrdinal = tileOrdinal,
            slotIndex = slotIndex,
        )

        return RoamBookSlot(
            stableSlotKey = packSlotKey(tileX, tileY, slotIndex),
            book = books[bookIndex],
            worldCenterX = worldX,
            worldCenterY = worldY,
            scaleTier = template.scaleTier,
            rotationDegrees = rotation,
            depthLayer = template.depthLayer,
        )
    }

    private fun resolveBookIndex(
        tileX: Int,
        tileY: Int,
        tileOrdinal: Long,
        slotIndex: Int,
    ): Int {
        val n = books.size
        if (n <= 1) return 0

        if (n < SLOTS_PER_TILE) {
            val col = slotIndex % GRID_COLS
            val row = slotIndex / GRID_COLS
            val globalCol = tileX.toLong() * GRID_COLS + col
            val globalRow = tileY.toLong() * GRID_ROWS + row
            val strideY = resolveCoprimeRowStride(n)
            val baseSlot = positiveMod(globalCol + globalRow * strideY, n)
            return feistelPermute(baseSlot, n, seed)
        }

        val globalSlotIndex = tileOrdinal * SLOTS_PER_TILE + slotIndex
        val cycle = globalSlotIndex / n
        val posInCycle = (globalSlotIndex % n).toInt()
        val cycleSeed = mix64(seed xor (cycle * HASH_GOLDEN_GAMMA))
        return feistelPermute(posInCycle, n, cycleSeed)
    }

    companion object {
        const val GRID_COLS = 4
        const val GRID_ROWS = 3
        const val SLOTS_PER_TILE = GRID_COLS * GRID_ROWS
        const val TILE_WIDTH = 6.60f
        const val TILE_HEIGHT = 6.75f
        const val COVER_ASPECT_RATIO = 0.70f

        private const val COL_PITCH = TILE_WIDTH / GRID_COLS
        private const val ROW_PITCH = TILE_HEIGHT / GRID_ROWS
        private const val MAX_SLOT_HALF_WIDTH = 0.90f
        private const val MAX_SLOT_HALF_HEIGHT = 1.15f
        private const val SERENDIPITY_MIN_DISTANCE = 2.4f
        private const val SERENDIPITY_MAX_DISTANCE = 6.2f

        private data class SlotTemplate(
            val baseX: Float,
            val baseY: Float,
            val scaleTier: RoamScaleTier,
            val depthLayer: RoamDepthLayer,
        )

        private val COLUMN_STAGGER_Y = floatArrayOf(0.00f, 0.44f, -0.20f, 0.28f)

        private val SLOT_TIERS = arrayOf(
            RoamScaleTier.Feature, RoamScaleTier.Pocket, RoamScaleTier.Standard, RoamScaleTier.Standard,
            RoamScaleTier.Pocket, RoamScaleTier.Standard, RoamScaleTier.Feature, RoamScaleTier.Pocket,
            RoamScaleTier.Standard, RoamScaleTier.Feature, RoamScaleTier.Pocket, RoamScaleTier.Standard,
        )

        private val SLOT_DEPTHS = arrayOf(
            RoamDepthLayer.Near, RoamDepthLayer.Far, RoamDepthLayer.Mid, RoamDepthLayer.Far,
            RoamDepthLayer.Mid, RoamDepthLayer.Near, RoamDepthLayer.Near, RoamDepthLayer.Far,
            RoamDepthLayer.Far, RoamDepthLayer.Mid, RoamDepthLayer.Near, RoamDepthLayer.Mid,
        )

        private val TILE_TEMPLATES: List<SlotTemplate> = List(SLOTS_PER_TILE) { index ->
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

private fun resolveCoprimeRowStride(n: Int): Long {
    if (n <= 2) return 1L
    val preferred = longArrayOf(3L, 2L, 5L, 7L, 4L, 1L)
    for (candidate in preferred) {
        val mod = candidate % n
        if (mod != 0L && gcd(mod, n.toLong()) == 1L) return mod
    }
    return 1L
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
