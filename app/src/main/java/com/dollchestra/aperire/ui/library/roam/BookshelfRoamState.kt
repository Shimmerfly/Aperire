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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

private const val INITIAL_SHUFFLE_SEED = 17L
private const val CHROME_AUTO_RESTORE_DELAY_MS = 1_200L
private const val FLING_FRICTION_MULTIPLIER = 1.65f
private const val MIN_FLING_SPEED_PX_PER_SEC = 120f
private const val MAX_FLING_SPEED_WORLD_PER_SEC = 28f
private const val SERENDIPITY_GLIDE_STIFFNESS = 115f
private const val SHUFFLE_WAVE_STIFFNESS = 260f
private const val SHUFFLE_WAVE_DAMPING = 0.78f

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

/**
 * 书架漫游视图的二维相机、惯性衰减、洗牌波纹、偶遇定焦与全屏沉浸 Chrome 状态机。
 */
@Stable
class BookshelfRoamState internal constructor(
    private val scope: CoroutineScope,
    initialSeed: Long = INITIAL_SHUFFLE_SEED,
) {
    val cameraWorldOffset: Animatable<Offset, AnimationVector2D> =
        Animatable(INITIAL_CAMERA_WORLD, Offset.VectorConverter)

    val shuffleWaveProgress: Animatable<Float, AnimationVector1D> = Animatable(1f)

    var shuffleSeed: Long by mutableLongStateOf(initialSeed)
        private set

    var serendipityRequestEpoch: Long by mutableLongStateOf(0L)
        private set

    var isChromeHidden: Boolean by mutableStateOf(false)
        private set

    var spotlight: RoamSpotlight? by mutableStateOf(null)
        private set

    var lastTappedSlotKey: Long? by mutableStateOf(null)
        private set

    private var motionJob: Job? = null
    private var chromeRestoreJob: Job? = null
    private var shuffleWaveJob: Job? = null
    private var serendipityCounter: Long = 0L
    private var lastSpotlightBookId: Long? = null

    fun markSlotTapped(slotKey: Long) {
        lastTappedSlotKey = slotKey
    }

    fun clearSpotlight() {
        spotlight = null
    }

    fun onDragStarted() {
        motionJob?.cancel()
        motionJob = null
        chromeRestoreJob?.cancel()
        chromeRestoreJob = null
        spotlight = null
        isChromeHidden = true
    }

    fun onPanDelta(deltaPx: Offset, worldUnitPx: Float) {
        if (worldUnitPx <= 1f) return
        val next = Offset(
            x = cameraWorldOffset.value.x - deltaPx.x / worldUnitPx,
            y = cameraWorldOffset.value.y - deltaPx.y / worldUnitPx,
        )
        motionJob?.cancel()
        motionJob = scope.launch {
            cameraWorldOffset.snapTo(next)
        }
    }

    fun onDragEnded(velocityPxPerSec: Offset, worldUnitPx: Float) {
        if (worldUnitPx <= 1f) {
            scheduleChromeAutoRestore()
            return
        }
        val speedPx = hypot(velocityPxPerSec.x, velocityPxPerSec.y)
        if (speedPx < MIN_FLING_SPEED_PX_PER_SEC) {
            scheduleChromeAutoRestore()
            return
        }

        val rawWorldVelocity = Offset(
            x = -velocityPxPerSec.x / worldUnitPx,
            y = -velocityPxPerSec.y / worldUnitPx,
        )
        val rawWorldSpeed = hypot(rawWorldVelocity.x, rawWorldVelocity.y)
        val clampedVelocity = if (rawWorldSpeed > MAX_FLING_SPEED_WORLD_PER_SEC && rawWorldSpeed > 0f) {
            val factor = MAX_FLING_SPEED_WORLD_PER_SEC / rawWorldSpeed
            Offset(rawWorldVelocity.x * factor, rawWorldVelocity.y * factor)
        } else {
            rawWorldVelocity
        }

        motionJob?.cancel()
        motionJob = scope.launch {
            try {
                cameraWorldOffset.animateDecay(
                    initialVelocity = clampedVelocity,
                    animationSpec = exponentialDecay(frictionMultiplier = FLING_FRICTION_MULTIPLIER),
                )
                scheduleChromeAutoRestore()
            } catch (_: CancellationException) {
                // 新手势或外部镜头控制已接管，保持当前隐藏态等待下一次停稳。
            }
        }
    }

    fun toggleChromeVisibility() {
        chromeRestoreJob?.cancel()
        chromeRestoreJob = null
        if (spotlight != null) {
            spotlight = null
        }
        isChromeHidden = !isChromeHidden
    }

    fun restoreChromeImmediately() {
        chromeRestoreJob?.cancel()
        chromeRestoreJob = null
        isChromeHidden = false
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
        chromeRestoreJob?.cancel()
        chromeRestoreJob = null
        isChromeHidden = true

        val arrivalEpoch = serendipityCounter
        motionJob?.cancel()
        motionJob = scope.launch {
            try {
                cameraWorldOffset.animateTo(
                    targetValue = Offset(targetSlot.worldCenterX, targetSlot.worldCenterY),
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = SERENDIPITY_GLIDE_STIFFNESS,
                    ),
                )
                spotlight = RoamSpotlight(
                    slotKey = targetSlot.stableSlotKey,
                    book = targetSlot.book,
                    epoch = arrivalEpoch,
                )
                onArrived(targetSlot)
                scheduleChromeAutoRestore()
            } catch (_: CancellationException) {
                // 用户中途接管拖动时静默中止定焦镜头。
            }
        }
        return true
    }

    private fun scheduleChromeAutoRestore() {
        chromeRestoreJob?.cancel()
        chromeRestoreJob = scope.launch {
            delay(CHROME_AUTO_RESTORE_DELAY_MS)
            isChromeHidden = false
        }
    }
}

@Composable
fun rememberBookshelfRoamState(): BookshelfRoamState {
    val scope = rememberCoroutineScope()
    return remember(scope) { BookshelfRoamState(scope = scope) }
}
