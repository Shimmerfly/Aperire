package com.dollchestra.aperire.ui.library.roam

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.PseudoRandomRoamSpatialField
import com.dollchestra.aperire.domain.library.RoamBookSlot
import com.dollchestra.aperire.domain.library.RoamSpatialField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

private const val INITIAL_SHUFFLE_SEED = 17L
private const val FLING_FRICTION_MULTIPLIER = 0.65f
private const val MIN_FLING_SPEED_PX_PER_SEC = 60f
private const val MAX_FLING_SPEED_WORLD_PER_SEC_AT_UNIT_ZOOM = 60f
private const val FLING_STOP_SPEED_WORLD_PER_SEC_AT_UNIT_ZOOM = 0.05f
private const val DOCK_REVEAL_SPEED_WORLD_PER_SEC_AT_UNIT_ZOOM = 0.11f
private const val SERENDIPITY_GLIDE_STIFFNESS = 115f
private const val SHUFFLE_WAVE_STIFFNESS = 260f
private const val SHUFFLE_WAVE_DAMPING = 0.78f
private const val ZOOM_SETTLE_STIFFNESS = 320f
private const val ZOOM_OVERSCROLL_DAMPING = 0.28f
private const val SERENDIPITY_MIN_ZOOM = 0.95f
private const val SERENDIPITY_MAX_ZOOM = 1.25f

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
 * 书架漫游视图的二维相机、双指缩放、长尾惯性衰减、洗牌波纹、偶遇定焦与底部 Dock 显隐状态机。
 */
@Stable
class BookshelfRoamState internal constructor(
    private val scope: CoroutineScope,
    initialSeed: Long = INITIAL_SHUFFLE_SEED,
) {
    val cameraWorldOffset: Animatable<Offset, AnimationVector2D> =
        Animatable(INITIAL_CAMERA_WORLD, Offset.VectorConverter)

    val cameraZoom: Animatable<Float, AnimationVector1D> = Animatable(ROAM_DEFAULT_ZOOM)

    val shuffleWaveProgress: Animatable<Float, AnimationVector1D> = Animatable(1f)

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

    private var motionJob: Job? = null
    private var shuffleWaveJob: Job? = null
    private var serendipityCounter: Long = 0L
    private var lastSpotlightBookId: Long? = null

    fun markSlotTapped(slotKey: Long) {
        lastTappedSlotKey = slotKey
    }

    fun clearSpotlight() {
        spotlight = null
    }

    fun stopMotionOnTouch(): Boolean {
        val activeJob = motionJob
        if (activeJob?.isActive != true) return false
        activeJob.cancel()
        motionJob = null
        return true
    }

    fun onDragStarted() {
        motionJob?.cancel()
        motionJob = null
        spotlight = null
        isDockHidden = true
    }

    fun onPanDelta(deltaPx: Offset, worldUnitPx: Float) {
        val effectiveUnitPx = worldUnitPx * cameraZoom.value.coerceAtLeast(ROAM_OVERSCROLL_MIN_ZOOM)
        if (effectiveUnitPx <= 1f) return
        val next = Offset(
            x = cameraWorldOffset.value.x - deltaPx.x / effectiveUnitPx,
            y = cameraWorldOffset.value.y - deltaPx.y / effectiveUnitPx,
        )
        motionJob?.cancel()
        motionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            cameraWorldOffset.snapTo(next)
        }
    }

    fun onZoomAndPan(
        zoomChange: Float,
        previousFocalFromCenterPx: Offset,
        currentFocalFromCenterPx: Offset,
        worldUnitPx: Float,
    ): Boolean {
        if (worldUnitPx <= 1f) return false
        val result = computeRoamZoomTransform(
            currentZoom = cameraZoom.value,
            currentCameraWorldOffset = cameraWorldOffset.value,
            zoomChange = zoomChange,
            previousFocalFromCenterPx = previousFocalFromCenterPx,
            currentFocalFromCenterPx = currentFocalFromCenterPx,
            worldUnitPx = worldUnitPx,
        )
        motionJob?.cancel()
        motionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            cameraZoom.snapTo(result.nextZoom)
            cameraWorldOffset.snapTo(result.nextCameraWorldOffset)
        }
        return result.crossedBoundary
    }

    fun onTransformEnded(
        velocityPxPerSec: Offset,
        worldUnitPx: Float,
        focalFromCenterPx: Offset,
    ) {
        val currentZoom = cameraZoom.value
        val targetZoom = currentZoom.coerceIn(ROAM_MIN_ZOOM, ROAM_MAX_ZOOM)
        if (abs(targetZoom - currentZoom) > 0.001f) {
            val currentCam = cameraWorldOffset.value
            val targetCam = if (worldUnitPx > 1f) {
                Offset(
                    x = currentCam.x + focalFromCenterPx.x * (1f / currentZoom - 1f / targetZoom) / worldUnitPx,
                    y = currentCam.y + focalFromCenterPx.y * (1f / currentZoom - 1f / targetZoom) / worldUnitPx,
                )
            } else {
                currentCam
            }
            val settleSpec = spring<Float>(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = ZOOM_SETTLE_STIFFNESS,
            )
            val camSettleSpec = spring<Offset>(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = ZOOM_SETTLE_STIFFNESS,
            )
            motionJob?.cancel()
            motionJob = scope.launch {
                try {
                    coroutineScope {
                        launch { cameraZoom.animateTo(targetZoom, animationSpec = settleSpec) }
                        launch { cameraWorldOffset.animateTo(targetCam, animationSpec = camSettleSpec) }
                    }
                    isDockHidden = false
                } catch (_: CancellationException) {
                    // 新手势已接管，等待下一次停稳。
                }
            }
            return
        }
        onDragEnded(velocityPxPerSec = velocityPxPerSec, worldUnitPx = worldUnitPx)
    }

    fun onDragEnded(velocityPxPerSec: Offset, worldUnitPx: Float) {
        val flingParams = resolveRoamFlingParams(
            velocityPxPerSec = velocityPxPerSec,
            worldUnitPx = worldUnitPx,
            zoom = cameraZoom.value,
        )
        if (flingParams == null) {
            isDockHidden = false
            return
        }

        motionJob?.cancel()
        motionJob = scope.launch {
            try {
                cameraWorldOffset.animateDecay(
                    initialVelocity = flingParams.initialWorldVelocity,
                    animationSpec = exponentialDecay(
                        frictionMultiplier = flingParams.frictionMultiplier,
                        absVelocityThreshold = flingParams.stopWorldSpeedThreshold,
                    ),
                ) {
                    // 残余速度进入最后 ~0.3s 极缓尾韵时同步唤起 Dock，与弹簧入场自然收口。
                    if (isDockHidden && hypot(velocity.x, velocity.y) <= flingParams.dockRevealWorldSpeedThreshold) {
                        isDockHidden = false
                    }
                }
                isDockHidden = false
            } catch (_: CancellationException) {
                // 新手势或外部镜头控制已接管，保持当前隐藏态等待下一次停稳。
            }
        }
    }

    fun toggleDockVisibility() {
        if (spotlight != null) {
            spotlight = null
        }
        isDockHidden = !isDockHidden
    }

    fun restoreDockImmediately() {
        isDockHidden = false
    }

    fun shuffle() {
        motionJob?.cancel()
        motionJob = null
        spotlight = null
        lastTappedSlotKey = null
        shuffleSeed += 1L

        shuffleWaveJob?.cancel()
        shuffleWaveJob = scope.launch {
            shuffleWaveProgress.snapTo(0f)
            shuffleWaveProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = SHUFFLE_WAVE_DAMPING,
                    stiffness = SHUFFLE_WAVE_STIFFNESS,
                ),
            )
        }
    }

    fun requestSerendipity() {
        serendipityRequestEpoch += 1L
    }

    fun flyToSerendipity(
        field: RoamSpatialField,
        preferredBookIds: Set<Long> = emptySet(),
        onArrived: (RoamBookSlot) -> Unit = {},
    ): Boolean {
        if (field.bookCount <= 0) return false
        serendipityCounter += 1L
        val currentCam = cameraWorldOffset.value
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
        spotlight = null
        isDockHidden = true

        val targetZoom = cameraZoom.value.coerceIn(SERENDIPITY_MIN_ZOOM, SERENDIPITY_MAX_ZOOM)
        val arrivalEpoch = serendipityCounter
        motionJob?.cancel()
        motionJob = scope.launch {
            try {
                coroutineScope {
                    launch {
                        cameraWorldOffset.animateTo(
                            targetValue = Offset(targetSlot.worldCenterX, targetSlot.worldCenterY),
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = SERENDIPITY_GLIDE_STIFFNESS,
                            ),
                        )
                    }
                    if (abs(targetZoom - cameraZoom.value) > 0.01f) {
                        launch {
                            cameraZoom.animateTo(
                                targetValue = targetZoom,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = SERENDIPITY_GLIDE_STIFFNESS,
                                ),
                            )
                        }
                    }
                }
                spotlight = RoamSpotlight(
                    slotKey = targetSlot.stableSlotKey,
                    book = targetSlot.book,
                    epoch = arrivalEpoch,
                )
                onArrived(targetSlot)
                isDockHidden = false
            } catch (_: CancellationException) {
                // 用户中途接管拖动时静默中止定焦镜头。
            }
        }
        return true
    }
}

@Composable
fun rememberBookshelfRoamState(): BookshelfRoamState {
    val scope = rememberCoroutineScope()
    return remember(scope) { BookshelfRoamState(scope = scope) }
}
