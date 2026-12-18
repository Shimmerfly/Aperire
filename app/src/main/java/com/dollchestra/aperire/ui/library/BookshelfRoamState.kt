package com.dollchestra.aperire.ui.library

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.PseudoRandomRoamSpatialField
import com.dollchestra.aperire.domain.library.RoamBookSlot
import com.dollchestra.aperire.domain.library.RoamSpatialField
import com.dollchestra.aperire.domain.library.RoamWorldBounds
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

private const val INITIAL_SHUFFLE_SEED = 17L
private const val FLING_FRICTION_MULTIPLIER = 0.65f
private const val DECAY_FRICTION_BASE = 4.2f
private const val MIN_FLING_SPEED_PX_PER_SEC = 60f
private const val MAX_FLING_SPEED_WORLD_PER_SEC_AT_UNIT_ZOOM = 60f
private const val FLING_STOP_SPEED_WORLD_PER_SEC_AT_UNIT_ZOOM = 0.05f
private const val DOCK_REVEAL_SPEED_WORLD_PER_SEC_AT_UNIT_ZOOM = 0.11f
private const val SERENDIPITY_GLIDE_STIFFNESS = 115f
private const val SHUFFLE_WAVE_STIFFNESS = 260f
private const val SHUFFLE_WAVE_DAMPING = 0.78f
private const val ZOOM_SETTLE_STIFFNESS = 320f
private const val ZOOM_OVERSCROLL_DAMPING = 0.28f
private const val PAN_OVERSCROLL_DAMPING = 0.28f
private const val PAN_OVERSCROLL_MAX_WORLD_AT_UNIT_ZOOM = 0.85f
private const val FLING_WALL_CUSHION_WORLD_AT_UNIT_ZOOM = 0.18f
private const val FINITE_CANVAS_MARGIN_WORLD = 0.45f
private const val SERENDIPITY_MIN_ZOOM = 0.95f
private const val SERENDIPITY_MAX_ZOOM = 1.25f
private const val NANOS_PER_SECOND = 1_000_000_000f
private const val MAX_FLING_FRAME_DT_SEC = 0.05f

internal const val ROAM_NO_SLOT_KEY = Long.MIN_VALUE
internal const val ROAM_DEFAULT_ZOOM = 1f
internal const val ROAM_MIN_ZOOM = 0.55f
internal const val ROAM_MAX_ZOOM = 1.85f
internal const val ROAM_OVERSCROLL_MIN_ZOOM = 0.45f
internal const val ROAM_OVERSCROLL_MAX_ZOOM = 2.15f

private val INITIAL_CAMERA_WORLD = Offset(
    x = PseudoRandomRoamSpatialField.TILE_WIDTH * 0.5f,
    y = PseudoRandomRoamSpatialField.TILE_HEIGHT * 0.5f,
)

@Immutable
data class RoamSpotlight(
    val slotKey: Long,
    val book: Book,
    val epoch: Long,
)

internal data class RoamZoomTransformResult(
    val nextZoom: Float,
    val nextCameraWorldOffset: Offset,
    val crossedBoundary: Boolean,
)

@Immutable
data class RoamViewportMetrics(
    val viewportSize: IntSize,
    val worldUnitPx: Float,
    val topInsetPx: Float = 0f,
    val bottomInsetPx: Float = 0f,
)

internal data class RoamCameraBounds(
    val minX: Float,
    val maxX: Float,
    val minY: Float,
    val maxY: Float,
) {
    fun clamp(offset: Offset): Offset = Offset(
        x = offset.x.coerceIn(minX, maxX),
        y = offset.y.coerceIn(minY, maxY),
    )

    fun isOutOfBounds(offset: Offset, epsilon: Float = 1e-3f): Boolean =
        offset.x < minX - epsilon ||
            offset.x > maxX + epsilon ||
            offset.y < minY - epsilon ||
            offset.y > maxY + epsilon
}

internal fun resolveRoamCameraBounds(
    worldBounds: RoamWorldBounds?,
    metrics: RoamViewportMetrics?,
    zoom: Float,
): RoamCameraBounds? {
    if (worldBounds == null || metrics == null) return null
    if (metrics.worldUnitPx <= 1f || metrics.viewportSize.width <= 0 || metrics.viewportSize.height <= 0) {
        return null
    }
    val safeZoom = zoom.coerceAtLeast(ROAM_OVERSCROLL_MIN_ZOOM)
    val effectiveUnitPx = metrics.worldUnitPx * safeZoom
    val halfViewW = (metrics.viewportSize.width * 0.5f) / effectiveUnitPx
    val halfViewH = (metrics.viewportSize.height * 0.5f) / effectiveUnitPx
    val topInsetWorld = metrics.topInsetPx.coerceAtLeast(0f) / effectiveUnitPx
    val bottomInsetWorld = metrics.bottomInsetPx.coerceAtLeast(0f) / effectiveUnitPx

    val rawMinX = (worldBounds.minX - FINITE_CANVAS_MARGIN_WORLD) + halfViewW
    val rawMaxX = (worldBounds.maxX + FINITE_CANVAS_MARGIN_WORLD) - halfViewW
    val (minX, maxX) = if (rawMinX <= rawMaxX) {
        rawMinX to rawMaxX
    } else {
        worldBounds.centerX to worldBounds.centerX
    }

    val rawMinY = (worldBounds.minY - FINITE_CANVAS_MARGIN_WORLD) + halfViewH - topInsetWorld
    val rawMaxY = (worldBounds.maxY + FINITE_CANVAS_MARGIN_WORLD) - halfViewH + bottomInsetWorld
    val (minY, maxY) = if (rawMinY <= rawMaxY) {
        rawMinY to rawMaxY
    } else {
        val midY = worldBounds.centerY + (bottomInsetWorld - topInsetWorld) * 0.5f
        midY to midY
    }

    return RoamCameraBounds(minX = minX, maxX = maxX, minY = minY, maxY = maxY)
}

internal fun applyRoamPanOverscroll(
    current: Offset,
    delta: Offset,
    bounds: RoamCameraBounds,
    zoom: Float,
): Offset {
    val maxOverscroll = PAN_OVERSCROLL_MAX_WORLD_AT_UNIT_ZOOM / zoom.coerceAtLeast(ROAM_OVERSCROLL_MIN_ZOOM)
    return Offset(
        x = applyAxisOverscrollDamping(current.x, delta.x, bounds.minX, bounds.maxX, maxOverscroll),
        y = applyAxisOverscrollDamping(current.y, delta.y, bounds.minY, bounds.maxY, maxOverscroll),
    )
}

private fun applyAxisOverscrollDamping(
    current: Float,
    delta: Float,
    minBound: Float,
    maxBound: Float,
    maxOverscroll: Float,
): Float {
    val proposed = current + delta
    val damped = when {
        current > maxBound && delta > 0f -> current + delta * PAN_OVERSCROLL_DAMPING
        current < minBound && delta < 0f -> current + delta * PAN_OVERSCROLL_DAMPING
        current <= maxBound && proposed > maxBound ->
            maxBound + (proposed - maxBound) * PAN_OVERSCROLL_DAMPING
        current >= minBound && proposed < minBound ->
            minBound - (minBound - proposed) * PAN_OVERSCROLL_DAMPING
        else -> proposed
    }
    return damped.coerceIn(minBound - maxOverscroll, maxBound + maxOverscroll)
}

internal fun computeRoamZoomTransform(
    currentZoom: Float,
    currentCameraWorldOffset: Offset,
    zoomChange: Float,
    previousFocalFromCenterPx: Offset,
    currentFocalFromCenterPx: Offset,
    worldUnitPx: Float,
): RoamZoomTransformResult {
    val safeCurrentZoom = currentZoom.coerceIn(ROAM_OVERSCROLL_MIN_ZOOM, ROAM_OVERSCROLL_MAX_ZOOM)
    val safeZoomChange = zoomChange.takeIf { it.isFinite() && it > 0f } ?: 1f
    val nextZoom = applyZoomOverscrollDamping(safeCurrentZoom, safeZoomChange)
    val nextCam = if (worldUnitPx > 1f) {
        Offset(
            x = currentCameraWorldOffset.x +
                previousFocalFromCenterPx.x / (worldUnitPx * safeCurrentZoom) -
                currentFocalFromCenterPx.x / (worldUnitPx * nextZoom),
            y = currentCameraWorldOffset.y +
                previousFocalFromCenterPx.y / (worldUnitPx * safeCurrentZoom) -
                currentFocalFromCenterPx.y / (worldUnitPx * nextZoom),
        )
    } else {
        currentCameraWorldOffset
    }
    val wasInBounds = safeCurrentZoom in ROAM_MIN_ZOOM..ROAM_MAX_ZOOM
    val isOutOfBounds = nextZoom !in ROAM_MIN_ZOOM..ROAM_MAX_ZOOM
    return RoamZoomTransformResult(
        nextZoom = nextZoom,
        nextCameraWorldOffset = nextCam,
        crossedBoundary = wasInBounds && isOutOfBounds,
    )
}

private fun applyZoomOverscrollDamping(currentZoom: Float, zoomChange: Float): Float {
    val proposed = currentZoom * zoomChange
    val damped = when {
        currentZoom > ROAM_MAX_ZOOM && zoomChange > 1f ->
            currentZoom * (1f + (zoomChange - 1f) * ZOOM_OVERSCROLL_DAMPING)
        currentZoom < ROAM_MIN_ZOOM && zoomChange < 1f ->
            currentZoom * (1f + (zoomChange - 1f) * ZOOM_OVERSCROLL_DAMPING)
        currentZoom <= ROAM_MAX_ZOOM && proposed > ROAM_MAX_ZOOM ->
            ROAM_MAX_ZOOM + (proposed - ROAM_MAX_ZOOM) * ZOOM_OVERSCROLL_DAMPING
        currentZoom >= ROAM_MIN_ZOOM && proposed < ROAM_MIN_ZOOM ->
            ROAM_MIN_ZOOM - (ROAM_MIN_ZOOM - proposed) * ZOOM_OVERSCROLL_DAMPING
        else -> proposed
    }
    return damped.coerceIn(ROAM_OVERSCROLL_MIN_ZOOM, ROAM_OVERSCROLL_MAX_ZOOM)
}

internal data class RoamFlingParams(
    val initialWorldVelocity: Offset,
    val frictionMultiplier: Float,
    val stopWorldSpeedThreshold: Float,
    val dockRevealWorldSpeedThreshold: Float,
)

internal fun resolveRoamFlingParams(
    velocityPxPerSec: Offset,
    worldUnitPx: Float,
    zoom: Float,
): RoamFlingParams? {
    val safeZoom = zoom.coerceAtLeast(ROAM_OVERSCROLL_MIN_ZOOM)
    val effectiveUnitPx = worldUnitPx * safeZoom
    if (effectiveUnitPx <= 1f) return null
    val speedPx = hypot(velocityPxPerSec.x, velocityPxPerSec.y)
    if (speedPx < MIN_FLING_SPEED_PX_PER_SEC) return null

    val rawWorldVelocity = Offset(
        x = -velocityPxPerSec.x / effectiveUnitPx,
        y = -velocityPxPerSec.y / effectiveUnitPx,
    )
    val rawWorldSpeed = hypot(rawWorldVelocity.x, rawWorldVelocity.y)
    val maxWorldSpeed = MAX_FLING_SPEED_WORLD_PER_SEC_AT_UNIT_ZOOM / safeZoom
    val clampedVelocity = if (rawWorldSpeed > maxWorldSpeed && rawWorldSpeed > 0f) {
        val factor = maxWorldSpeed / rawWorldSpeed
        Offset(rawWorldVelocity.x * factor, rawWorldVelocity.y * factor)
    } else {
        rawWorldVelocity
    }
    val stopThreshold = FLING_STOP_SPEED_WORLD_PER_SEC_AT_UNIT_ZOOM / safeZoom
    if (hypot(clampedVelocity.x, clampedVelocity.y) <= stopThreshold) return null

    return RoamFlingParams(
        initialWorldVelocity = clampedVelocity,
        frictionMultiplier = FLING_FRICTION_MULTIPLIER,
        stopWorldSpeedThreshold = stopThreshold,
        dockRevealWorldSpeedThreshold = DOCK_REVEAL_SPEED_WORLD_PER_SEC_AT_UNIT_ZOOM / safeZoom,
    )
}

/**
 * 无锁漫游相机与物理状态机：触摸热路径零协程、零装箱直接写入原始浮点状态，
 * 惯性衰减、边界回弹、洗牌波纹及按压/聚焦反馈全部在单帧循环中零分配驱动。
 */
@Stable
class BookshelfRoamState internal constructor(
    private val scope: CoroutineScope,
    initialSeed: Long = INITIAL_SHUFFLE_SEED,
) {
    var cameraX: Float by mutableFloatStateOf(INITIAL_CAMERA_WORLD.x)
        private set

    var cameraY: Float by mutableFloatStateOf(INITIAL_CAMERA_WORLD.y)
        private set

    var cameraZoom: Float by mutableFloatStateOf(ROAM_DEFAULT_ZOOM)
        private set

    var shuffleWaveProgress: Float by mutableFloatStateOf(1f)
        private set

    val cameraWorldOffset: Offset
        get() = Offset(cameraX, cameraY)

    var shuffleSeed: Long by mutableLongStateOf(initialSeed)
        private set

    var serendipityRequestEpoch: Long by mutableLongStateOf(0L)
        private set

    var isDockHidden: Boolean by mutableStateOf(false)
        private set

    var spotlight: RoamSpotlight? by mutableStateOf(null)
        private set

    var lastTappedSlotKey: Long? by mutableStateOf(null)
        private set

    internal var pressedSlotKey: Long by mutableLongStateOf(ROAM_NO_SLOT_KEY)
        private set

    internal var pressFeedbackProgress: Float by mutableFloatStateOf(0f)
        private set

    internal var spotlightVisualSlotKey: Long by mutableLongStateOf(ROAM_NO_SLOT_KEY)
        private set

    internal var spotlightBoostProgress: Float by mutableFloatStateOf(0f)
        private set

    private var motionJob: Job? = null
    private var shuffleWaveJob: Job? = null
    private var pressJob: Job? = null
    private var spotlightAnimJob: Job? = null
    private var serendipityCounter: Long = 0L
    private var lastSpotlightBookId: Long? = null

    fun markSlotTapped(slotKey: Long) {
        lastTappedSlotKey = slotKey
    }

    internal fun setPressedSlot(slotKey: Long?) {
        val targetKey = slotKey ?: ROAM_NO_SLOT_KEY
        if (targetKey == ROAM_NO_SLOT_KEY) {
            if (pressedSlotKey == ROAM_NO_SLOT_KEY && pressFeedbackProgress <= 0.001f) return
            pressJob?.cancel()
            pressJob = scope.launch {
                try {
                    animate(
                        initialValue = pressFeedbackProgress,
                        targetValue = 0f,
                        animationSpec = MotionTokens.BouncyInteractiveFloat,
                    ) { value, _ ->
                        pressFeedbackProgress = value
                    }
                    pressFeedbackProgress = 0f
                    pressedSlotKey = ROAM_NO_SLOT_KEY
                } catch (_: CancellationException) {
                    // 新按压已接管。
                }
            }
        } else {
            if (pressedSlotKey == targetKey && pressJob?.isActive == true) return
            pressedSlotKey = targetKey
            pressJob?.cancel()
            pressJob = scope.launch {
                try {
                    animate(
                        initialValue = pressFeedbackProgress,
                        targetValue = 1f,
                        animationSpec = MotionTokens.BouncyInteractiveFloat,
                    ) { value, _ ->
                        pressFeedbackProgress = value
                    }
                } catch (_: CancellationException) {
                    // 抬手或滑动已取消按压。
                }
            }
        }
    }

    fun clearSpotlight() {
        if (spotlight == null && spotlightBoostProgress <= 0.001f) return
        spotlight = null
        animateSpotlightBoost(target = 0f, clearKeyOnFinish = true)
    }

    fun stopMotionOnTouch(): Boolean {
        val activeJob = motionJob
        if (activeJob?.isActive != true) return false
        activeJob.cancel()
        motionJob = null
        return true
    }

    fun onDragStarted() {
        cancelMotion()
        clearSpotlight()
        setPressedSlot(null)
        isDockHidden = true
    }

    fun onPanDelta(
        deltaPx: Offset,
        worldUnitPx: Float,
        worldBounds: RoamWorldBounds? = null,
        viewportMetrics: RoamViewportMetrics? = null,
    ) {
        val safeZoom = cameraZoom.coerceAtLeast(ROAM_OVERSCROLL_MIN_ZOOM)
        val effectiveUnitPx = worldUnitPx * safeZoom
        if (effectiveUnitPx <= 1f) return
        val worldDelta = Offset(
            x = -deltaPx.x / effectiveUnitPx,
            y = -deltaPx.y / effectiveUnitPx,
        )
        val currentCam = Offset(cameraX, cameraY)
        val cameraBounds = resolveRoamCameraBounds(worldBounds, viewportMetrics, safeZoom)
        val next = if (cameraBounds != null) {
            applyRoamPanOverscroll(currentCam, worldDelta, cameraBounds, safeZoom)
        } else {
            currentCam + worldDelta
        }
        cancelMotion()
        cameraX = next.x
        cameraY = next.y
    }

    fun onZoomAndPan(
        zoomChange: Float,
        previousFocalFromCenterPx: Offset,
        currentFocalFromCenterPx: Offset,
        worldUnitPx: Float,
        worldBounds: RoamWorldBounds? = null,
        viewportMetrics: RoamViewportMetrics? = null,
    ): Boolean {
        if (worldUnitPx <= 1f) return false
        val currentCam = Offset(cameraX, cameraY)
        val result = computeRoamZoomTransform(
            currentZoom = cameraZoom,
            currentCameraWorldOffset = currentCam,
            zoomChange = zoomChange,
            previousFocalFromCenterPx = previousFocalFromCenterPx,
            currentFocalFromCenterPx = currentFocalFromCenterPx,
            worldUnitPx = worldUnitPx,
        )
        val cameraBounds = resolveRoamCameraBounds(worldBounds, viewportMetrics, result.nextZoom)
        val boundedCam = if (cameraBounds != null) {
            applyRoamPanOverscroll(
                current = currentCam,
                delta = result.nextCameraWorldOffset - currentCam,
                bounds = cameraBounds,
                zoom = result.nextZoom,
            )
        } else {
            result.nextCameraWorldOffset
        }
        cancelMotion()
        cameraZoom = result.nextZoom
        cameraX = boundedCam.x
        cameraY = boundedCam.y
        return result.crossedBoundary
    }

    fun onTransformEnded(
        velocityPxPerSec: Offset,
        worldUnitPx: Float,
        focalFromCenterPx: Offset,
        worldBounds: RoamWorldBounds? = null,
        viewportMetrics: RoamViewportMetrics? = null,
    ) {
        val currentZoom = cameraZoom
        val targetZoom = currentZoom.coerceIn(ROAM_MIN_ZOOM, ROAM_MAX_ZOOM)
        val zoomNeedsSettle = abs(targetZoom - currentZoom) > 0.001f
        val currentCam = Offset(cameraX, cameraY)
        val zoomAdjustedCam = if (zoomNeedsSettle && worldUnitPx > 1f) {
            Offset(
                x = currentCam.x + focalFromCenterPx.x * (1f / currentZoom - 1f / targetZoom) / worldUnitPx,
                y = currentCam.y + focalFromCenterPx.y * (1f / currentZoom - 1f / targetZoom) / worldUnitPx,
            )
        } else {
            currentCam
        }
        val targetBounds = resolveRoamCameraBounds(worldBounds, viewportMetrics, targetZoom)
        val targetCam = targetBounds?.clamp(zoomAdjustedCam) ?: zoomAdjustedCam
        val camNeedsSettle = targetBounds?.isOutOfBounds(zoomAdjustedCam) == true

        if (zoomNeedsSettle || camNeedsSettle) {
            settleCameraAndZoom(
                targetZoom = if (zoomNeedsSettle) targetZoom else null,
                targetCam = targetCam,
            )
            return
        }
        onDragEnded(
            velocityPxPerSec = velocityPxPerSec,
            worldUnitPx = worldUnitPx,
            worldBounds = worldBounds,
            viewportMetrics = viewportMetrics,
        )
    }

    fun onDragEnded(
        velocityPxPerSec: Offset,
        worldUnitPx: Float,
        worldBounds: RoamWorldBounds? = null,
        viewportMetrics: RoamViewportMetrics? = null,
    ) {
        val safeZoom = cameraZoom.coerceAtLeast(ROAM_OVERSCROLL_MIN_ZOOM)
        val cameraBounds = resolveRoamCameraBounds(worldBounds, viewportMetrics, safeZoom)
        val currentCam = Offset(cameraX, cameraY)
        if (cameraBounds != null && cameraBounds.isOutOfBounds(currentCam)) {
            settleCameraAndZoom(
                targetZoom = null,
                targetCam = cameraBounds.clamp(currentCam),
            )
            return
        }

        val flingParams = resolveRoamFlingParams(
            velocityPxPerSec = velocityPxPerSec,
            worldUnitPx = worldUnitPx,
            zoom = cameraZoom,
        )
        if (flingParams == null) {
            isDockHidden = false
            return
        }

        cancelMotion()
        motionJob = scope.launch {
            runDecayFling(
                flingParams = flingParams,
                cameraBounds = cameraBounds,
                safeZoom = safeZoom,
            )
        }
    }

    fun reconcileCameraBounds(
        worldBounds: RoamWorldBounds?,
        viewportMetrics: RoamViewportMetrics?,
        animate: Boolean = true,
    ) {
        val targetZoom = cameraZoom.coerceIn(ROAM_MIN_ZOOM, ROAM_MAX_ZOOM)
        val cameraBounds = resolveRoamCameraBounds(worldBounds, viewportMetrics, targetZoom) ?: return
        val currentCam = Offset(cameraX, cameraY)
        if (!cameraBounds.isOutOfBounds(currentCam)) return
        val targetCam = cameraBounds.clamp(currentCam)
        cancelMotion()
        if (!animate) {
            cameraX = targetCam.x
            cameraY = targetCam.y
            return
        }
        motionJob = scope.launch {
            try {
                animateCameraTo(targetCam, stiffness = ZOOM_SETTLE_STIFFNESS)
            } catch (_: CancellationException) {
                // 新手势已接管。
            }
        }
    }

    fun toggleDockVisibility() {
        if (spotlight != null) {
            clearSpotlight()
        }
        isDockHidden = !isDockHidden
    }

    fun restoreDockImmediately() {
        isDockHidden = false
    }

    fun shuffle() {
        cancelMotion()
        clearSpotlight()
        setPressedSlot(null)
        lastTappedSlotKey = null
        shuffleSeed += 1L

        shuffleWaveJob?.cancel()
        shuffleWaveProgress = 0f
        shuffleWaveJob = scope.launch {
            try {
                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = SHUFFLE_WAVE_DAMPING,
                        stiffness = SHUFFLE_WAVE_STIFFNESS,
                    ),
                ) { value, _ ->
                    shuffleWaveProgress = value
                }
                shuffleWaveProgress = 1f
            } catch (_: CancellationException) {
                // 下一次洗牌已接管。
            }
        }
    }

    fun requestSerendipity() {
        serendipityRequestEpoch += 1L
    }

    fun flyToSerendipity(
        field: RoamSpatialField,
        preferredBookIds: Set<Long> = emptySet(),
        viewportMetrics: RoamViewportMetrics? = null,
        onArrived: (RoamBookSlot) -> Unit = {},
    ): Boolean {
        if (field.bookCount <= 0) return false
        serendipityCounter += 1L
        val currentCam = Offset(cameraX, cameraY)
        val exclude = lastSpotlightBookId?.let(::setOf).orEmpty()
        val targetSlot = field.pickSerendipitySlot(
            cameraX = currentCam.x,
            cameraY = currentCam.y,
            excludeBookIds = exclude,
            preferredBookIds = preferredBookIds,
            randomSeed = serendipityCounter * 31L + shuffleSeed,
        ) ?: return false

        lastSpotlightBookId = targetSlot.book.id
        lastTappedSlotKey = targetSlot.stableSlotKey
        clearSpotlight()
        setPressedSlot(null)
        isDockHidden = true

        val targetZoom = cameraZoom.coerceIn(SERENDIPITY_MIN_ZOOM, SERENDIPITY_MAX_ZOOM)
        val rawTargetCam = Offset(targetSlot.worldCenterX, targetSlot.worldCenterY)
        val targetCam = resolveRoamCameraBounds(field.worldBounds, viewportMetrics, targetZoom)
            ?.clamp(rawTargetCam)
            ?: rawTargetCam
        val arrivalEpoch = serendipityCounter
        cancelMotion()
        motionJob = scope.launch {
            try {
                coroutineScope {
                    launch { animateCameraTo(targetCam, stiffness = SERENDIPITY_GLIDE_STIFFNESS) }
                    if (abs(targetZoom - cameraZoom) > 0.01f) {
                        launch {
                            animate(
                                initialValue = cameraZoom,
                                targetValue = targetZoom,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = SERENDIPITY_GLIDE_STIFFNESS,
                                ),
                            ) { value, _ ->
                                cameraZoom = value
                            }
                            cameraZoom = targetZoom
                        }
                    }
                }
                spotlight = RoamSpotlight(
                    slotKey = targetSlot.stableSlotKey,
                    book = targetSlot.book,
                    epoch = arrivalEpoch,
                )
                spotlightVisualSlotKey = targetSlot.stableSlotKey
                animateSpotlightBoost(target = 1f, clearKeyOnFinish = false)
                onArrived(targetSlot)
                isDockHidden = false
            } catch (_: CancellationException) {
                // 用户中途接管拖动时静默中止定焦镜头。
            }
        }
        return true
    }

    private fun cancelMotion() {
        val active = motionJob ?: return
        active.cancel()
        motionJob = null
    }

    private fun animateSpotlightBoost(
        target: Float,
        clearKeyOnFinish: Boolean,
    ) {
        spotlightAnimJob?.cancel()
        spotlightAnimJob = scope.launch {
            try {
                animate(
                    initialValue = spotlightBoostProgress,
                    targetValue = target,
                    animationSpec = MotionTokens.BouncyInteractiveFloat,
                ) { value, _ ->
                    spotlightBoostProgress = value
                }
                spotlightBoostProgress = target
                if (clearKeyOnFinish) {
                    spotlightVisualSlotKey = ROAM_NO_SLOT_KEY
                }
            } catch (_: CancellationException) {
                // 新聚焦状态已接管。
            }
        }
    }

    private fun settleCameraAndZoom(
        targetZoom: Float?,
        targetCam: Offset,
    ) {
        cancelMotion()
        motionJob = scope.launch {
            try {
                coroutineScope {
                    if (targetZoom != null) {
                        launch {
                            animate(
                                initialValue = cameraZoom,
                                targetValue = targetZoom,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = ZOOM_SETTLE_STIFFNESS,
                                ),
                            ) { value, _ ->
                                cameraZoom = value
                            }
                            cameraZoom = targetZoom
                        }
                    }
                    launch { animateCameraTo(targetCam, stiffness = ZOOM_SETTLE_STIFFNESS) }
                }
                isDockHidden = false
            } catch (_: CancellationException) {
                // 新手势已接管，等待下一次停稳。
            }
        }
    }

    private suspend fun animateCameraTo(
        targetCam: Offset,
        stiffness: Float,
    ) {
        val startX = cameraX
        val startY = cameraY
        val dx = targetCam.x - startX
        val dy = targetCam.y - startY
        if (abs(dx) < 1e-4f && abs(dy) < 1e-4f) {
            cameraX = targetCam.x
            cameraY = targetCam.y
            return
        }
        animate(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = stiffness,
            ),
        ) { progress, _ ->
            cameraX = startX + dx * progress
            cameraY = startY + dy * progress
        }
        cameraX = targetCam.x
        cameraY = targetCam.y
    }

    private suspend fun runDecayFling(
        flingParams: RoamFlingParams,
        cameraBounds: RoamCameraBounds?,
        safeZoom: Float,
    ) {
        val decayRate = DECAY_FRICTION_BASE * flingParams.frictionMultiplier
        val cushion = if (cameraBounds != null) FLING_WALL_CUSHION_WORLD_AT_UNIT_ZOOM / safeZoom else 0f
        val lowerX = (cameraBounds?.minX ?: 0f) - cushion
        val upperX = (cameraBounds?.maxX ?: 0f) + cushion
        val lowerY = (cameraBounds?.minY ?: 0f) - cushion
        val upperY = (cameraBounds?.maxY ?: 0f) + cushion

        var vx = flingParams.initialWorldVelocity.x
        var vy = flingParams.initialWorldVelocity.y
        var lastFrameNanos = 0L

        try {
            while (hypot(vx, vy) > flingParams.stopWorldSpeedThreshold) {
                withFrameNanos { frameNanos ->
                    if (lastFrameNanos == 0L) {
                        lastFrameNanos = frameNanos
                        return@withFrameNanos
                    }
                    val dtSec = ((frameNanos - lastFrameNanos) / NANOS_PER_SECOND)
                        .coerceIn(0f, MAX_FLING_FRAME_DT_SEC)
                    lastFrameNanos = frameNanos
                    if (dtSec <= 0f) return@withFrameNanos

                    val decayFactor = exp(-decayRate * dtSec)
                    val stepScale = (1f - decayFactor) / decayRate
                    var nextX = cameraX + vx * stepScale
                    var nextY = cameraY + vy * stepScale
                    vx *= decayFactor
                    vy *= decayFactor

                    if (cameraBounds != null) {
                        nextX = clampFlingAxis(nextX, vx, lowerX, upperX) { vx = 0f }
                        nextY = clampFlingAxis(nextY, vy, lowerY, upperY) { vy = 0f }
                    }

                    cameraX = nextX
                    cameraY = nextY
                    if (isDockHidden && hypot(vx, vy) <= flingParams.dockRevealWorldSpeedThreshold) {
                        isDockHidden = false
                    }
                }
            }
            if (cameraBounds != null) {
                val currentCam = Offset(cameraX, cameraY)
                if (cameraBounds.isOutOfBounds(currentCam)) {
                    animateCameraTo(
                        targetCam = cameraBounds.clamp(currentCam),
                        stiffness = ZOOM_SETTLE_STIFFNESS,
                    )
                }
            }
            isDockHidden = false
        } catch (_: CancellationException) {
            // 新手势或外部镜头控制已接管。
        }
    }

    private inline fun clampFlingAxis(
        pos: Float,
        vel: Float,
        lower: Float,
        upper: Float,
        onHitWall: () -> Unit,
    ): Float = when {
        pos <= lower && vel < 0f -> {
            onHitWall()
            lower
        }
        pos >= upper && vel > 0f -> {
            onHitWall()
            upper
        }
        else -> pos
    }
}

@Composable
fun rememberBookshelfRoamState(): BookshelfRoamState {
    val scope = rememberCoroutineScope()
    return remember(scope) { BookshelfRoamState(scope = scope) }
}
