package com.dollchestra.aperire.ui.navigation

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.reader.CurlGeometry
import com.dollchestra.aperire.domain.reader.PageTurnMath
import com.dollchestra.aperire.ui.components.book.BookCoverArtwork
import com.dollchestra.aperire.ui.components.book.PageBlockDepth
import com.dollchestra.aperire.ui.components.book.coverCutEdgeColor
import com.dollchestra.aperire.ui.components.book.coverLighting
import com.dollchestra.aperire.ui.components.book.pageBlock
import com.dollchestra.aperire.ui.components.rememberFormattedCreatorList
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sqrt

internal object BookCoverTransitionDefaults {
    const val VISIBILITY_THRESHOLD = 0.001f
    const val PREDICTIVE_MIN_START_EXPAND = 0.05f
    const val PREDICTIVE_DT_MIN_SEC = 0.004f
    const val PREDICTIVE_DT_MAX_SEC = 0.1f
    const val PREDICTIVE_MAX_VELOCITY = 6f
    const val PREDICTIVE_VELOCITY_EMA_ALPHA = 0.35f
    const val FALLBACK_SOURCE_SCALE = 0.42f
    const val SOURCE_REVEAL_START_PROGRESS = 0.70f
    const val MIN_ASPECT_RATIO = 0.1f
    const val NANOS_PER_SECOND = 1_000_000_000f
    const val MIN_LAYER_SCALE = 0.01f
    const val MIN_CLIP_RADIUS_PX = 0.1f
    const val CIRCULAR_RADIUS_EPSILON_PX = 0.05f
    const val ASPECT_CLIP_EPSILON = 0.002f
    const val STATE_SPRING_STIFFNESS = 1600f
    const val BOOK_OPEN_SPRING_STIFFNESS = 220f
    const val BOOK_CLOSE_SPRING_STIFFNESS = 240f
    const val BOOK_OPEN_FLIP_START_PROGRESS = 0.14f
    const val BOOK_OPEN_FLIP_END_PROGRESS = 0.82f
    const val BOOK_OPEN_MAX_ROTATION_DEG = -108f
    const val BOOK_OPEN_BACKFACE_THRESHOLD_DEG = -90f
    const val BOOK_OPEN_MAX_SHEETS = 5
    const val BOOK_OPEN_LAST_SHEET_START = 0.28f
    const val BOOK_OPEN_FIRST_SHEET_END = 0.76f
    const val BOOK_OPEN_SHEET_ANCHOR = 0.76f
    const val BOOK_OPEN_CAMERA_DISTANCE_FACTOR = 16f
    const val BOOK_OPEN_SCRIM_MAX_ALPHA = 0.28f
    const val BOOK_OPEN_COVER_SHADE_MAX_ALPHA = 0.30f
    const val BOOK_OPEN_CAST_SHADOW_MAX_ALPHA = 0.34f
    const val BOOK_OPEN_CAST_SHADOW_WIDTH_FRACTION = 0.22f
    const val BOOK_OPEN_SPINE_CREASE_WIDTH_FRACTION = 0.06f
    const val BOOK_OPEN_SPINE_CREASE_ALPHA = 0.14f
    const val TARGET_SETTLE_MAX_WAIT_FRAMES = 18

    // 临界阻尼彻底消除落位过冲抖动，高刚度保证起飞轻快、归位干脆。
    fun stateSpring(stiffness: Float = STATE_SPRING_STIFFNESS): FiniteAnimationSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = stiffness,
        visibilityThreshold = VISIBILITY_THRESHOLD,
    )
}

enum class CoverFlightStyle {
    CoverPage,
    BookOpen3D,
}

@Stable
class ActiveCoverTransition(
    val bookId: Long,
    val baseAlphaProvider: () -> Float,
    val hideSourceFaceProvider: () -> Boolean,
)

val LocalCoverFlightCoordinator = staticCompositionLocalOf<CoverFlightCoordinator?> { null }
val LocalCoverAnchorVisibleProvider = compositionLocalOf<() -> Boolean> { { true } }
val LocalActiveCoverTransition = compositionLocalOf<ActiveCoverTransition?> { null }

fun Modifier.coverAnchor(bookId: Long?, hasPageBlock: Boolean = false): Modifier =
    if (bookId == null) this else this then CoverAnchorElement(bookId, hasPageBlock)

/**
 * 封面展开与收合单源转场控制器：
 * 仅驱动唯一响应式状态 [expandProgress]，其余通道均在 Draw/graphicsLayer 阶段零分配纯函数派生。
 */
@Stable
internal class CoverTransitionController(
    private val scope: CoroutineScope,
    initialOpen: Boolean = false,
) {
    enum class Mode {
        IdleClosed,
        Opening,
        IdleOpen,
        PredictiveBack,
        Closing,
    }

    var mode: Mode by mutableStateOf(if (initialOpen) Mode.IdleOpen else Mode.IdleClosed)
        private set

    var expandProgress: Float by mutableFloatStateOf(if (initialOpen) 1f else 0f)
        private set

    val mainScreenAlpha: Float
        get() = (1f - expandProgress.coerceIn(0f, 1f) * 1.15f).coerceIn(0f, 1f)

    val navBarHideProgress: Float
        get() = (expandProgress.coerceIn(0f, 1f) * 1.3f).coerceIn(0f, 1f)

    val readerBackdropAlpha: Float
        get() = ((expandProgress.coerceIn(0f, 1f) - 0.65f) / 0.35f).coerceIn(0f, 1f)

    val coverBlurAlpha: Float
        get() = expandProgress.coerceIn(0f, 1f)

    private var expandVelocity = 0f
    private var animationJob: Job? = null
    private var predictiveStartExpand = 1f
    private var lastPredictiveTimeNanos = 0L

    fun startOpening(
        needsComposeSettle: Boolean,
        stiffness: Float = BookCoverTransitionDefaults.STATE_SPRING_STIFFNESS,
        isReadyToSettle: () -> Boolean = { true },
        onFinished: () -> Unit = {},
    ) {
        cancelAnimationJob()
        mode = Mode.Opening
        launchSpring(
            target = 1f,
            waitOneComposeFrame = needsComposeSettle,
            stiffness = stiffness,
            isReadyToSettle = isReadyToSettle,
        ) {
            mode = Mode.IdleOpen
            onFinished()
        }
    }

    fun startClosing(
        stiffness: Float = BookCoverTransitionDefaults.STATE_SPRING_STIFFNESS,
        onFinished: () -> Unit = {},
    ) {
        cancelAnimationJob()
        mode = Mode.Closing
        launchSpring(target = 0f, waitOneComposeFrame = false, stiffness = stiffness) {
            mode = Mode.IdleClosed
            onFinished()
        }
    }

    fun beginPredictiveBack() {
        cancelAnimationJob()
        mode = Mode.PredictiveBack
        predictiveStartExpand = expandProgress.coerceIn(BookCoverTransitionDefaults.PREDICTIVE_MIN_START_EXPAND, 1f)
        expandVelocity = 0f
        lastPredictiveTimeNanos = 0L
    }

    fun updatePredictiveBack(progress: Float) {
        if (mode != Mode.PredictiveBack) return
        val clamped = progress.coerceIn(0f, 1f)
        val now = System.nanoTime()
        val nextExpand = (predictiveStartExpand * (1f - clamped)).coerceIn(0f, 1f)
        val prevTime = lastPredictiveTimeNanos
        if (prevTime > 0L) {
            val rawDtSec = (now - prevTime) / BookCoverTransitionDefaults.NANOS_PER_SECOND
            if (rawDtSec >= BookCoverTransitionDefaults.PREDICTIVE_DT_MIN_SEC) {
                val dtSec = rawDtSec.coerceAtMost(BookCoverTransitionDefaults.PREDICTIVE_DT_MAX_SEC)
                val maxVel = BookCoverTransitionDefaults.PREDICTIVE_MAX_VELOCITY
                val instantVel = ((nextExpand - expandProgress) / dtSec).coerceIn(-maxVel, maxVel)
                expandVelocity = lerp(
                    expandVelocity,
                    instantVel,
                    BookCoverTransitionDefaults.PREDICTIVE_VELOCITY_EMA_ALPHA,
                )
            }
        }
        lastPredictiveTimeNanos = now
        expandProgress = nextExpand
    }

    fun commitPredictiveBack(
        stiffness: Float = BookCoverTransitionDefaults.STATE_SPRING_STIFFNESS,
        onFinished: () -> Unit = {},
    ) {
        startClosing(stiffness = stiffness, onFinished = onFinished)
    }

    fun cancelPredictiveBack(
        stiffness: Float = BookCoverTransitionDefaults.STATE_SPRING_STIFFNESS,
        isReadyToSettle: () -> Boolean = { true },
        onFinished: () -> Unit = {},
    ) {
        startOpening(
            needsComposeSettle = false,
            stiffness = stiffness,
            isReadyToSettle = isReadyToSettle,
            onFinished = onFinished,
        )
    }

    fun snapOpen() {
        cancelAnimationJob()
        mode = Mode.IdleOpen
        expandProgress = 1f
        expandVelocity = 0f
    }

    fun snapClosed() {
        cancelAnimationJob()
        mode = Mode.IdleClosed
        expandProgress = 0f
        expandVelocity = 0f
    }

    fun cancel() {
        cancelAnimationJob()
        expandVelocity = 0f
    }

    private fun cancelAnimationJob() {
        animationJob?.cancel()
        animationJob = null
    }

    private fun launchSpring(
        target: Float,
        waitOneComposeFrame: Boolean,
        stiffness: Float,
        isReadyToSettle: () -> Boolean = { true },
        onSettled: () -> Unit,
    ) {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val self = coroutineContext[Job]
            try {
                if (waitOneComposeFrame) {
                    withFrameNanos { }
                }
                val startValue = expandProgress.coerceIn(0f, 1f)
                val safeInitialVelocity = clampNoOvershootVelocity(
                    start = startValue,
                    target = target,
                    velocity = expandVelocity,
                    stiffness = stiffness,
                )
                animate(
                    initialValue = startValue,
                    targetValue = target,
                    initialVelocity = safeInitialVelocity,
                    animationSpec = BookCoverTransitionDefaults.stateSpring(stiffness),
                ) { value, velocity ->
                    expandProgress = value.coerceIn(0f, 1f)
                    expandVelocity = velocity
                }
                expandProgress = target
                expandVelocity = 0f
                var waitedFrames = 0
                while (!isReadyToSettle() && waitedFrames < BookCoverTransitionDefaults.TARGET_SETTLE_MAX_WAIT_FRAMES) {
                    withFrameNanos { }
                    waitedFrames += 1
                }
                onSettled()
            } finally {
                if (animationJob === self) {
                    animationJob = null
                }
            }
        }
        animationJob = job
        job.start()
    }
}

@Composable
internal fun rememberCoverTransitionController(
    initialOpen: Boolean = false,
): CoverTransitionController {
    val scope = rememberCoroutineScope()
    return remember(scope) {
        CoverTransitionController(scope = scope, initialOpen = initialOpen)
    }
}

internal data class CoverFlightSprite(
    val size: IntSize,
    val faceSize: IntSize,
    val image: ImageBitmap?,
)

internal data class CoverFlightSource(
    val rect: Rect,
    val hasPageBlock: Boolean = false,
    val rotationZ: Float = 0f,
    val sprite: CoverFlightSprite? = null,
) {
    // 普通锚点只包含封面，漫游贴图还包含右侧和底部的书芯。
    val faceRect: Rect = if (sprite == null || !hasPageBlock) {
        rect
    } else {
        Rect(
            left = rect.left,
            top = rect.top,
            right = rect.left + rect.width * sprite.faceSize.width / sprite.size.width,
            bottom = rect.top + rect.height * sprite.faceSize.height / sprite.size.height,
        )
    }
}

internal class CoverAnchorEntry(
    val bookId: Long,
    val hasPageBlock: Boolean,
    var coordinates: LayoutCoordinates,
    var isVisibleProvider: () -> Boolean,
)

/**
 * 轻量书封舞台坐标注册表，仅在布局坐标变更与起止瞬间计算边界，避免列表滑动产生 Lookahead 或重组开销。
 */
@Stable
class CoverFlightCoordinator {
    var stageRootCoordinates: LayoutCoordinates? = null
    private val sourceAnchors = LinkedHashMap<Any, CoverAnchorEntry>()
    private val dynamicSourceProviders = LinkedHashMap<Any, (Long) -> CoverFlightSource?>()
    private var targetCoverAnchor: Pair<Long, LayoutCoordinates>? = null

    internal fun registerDynamicSourceProvider(
        token: Any,
        provider: (Long) -> CoverFlightSource?,
    ) {
        dynamicSourceProviders[token] = provider
    }

    fun unregisterDynamicSourceProvider(token: Any) {
        dynamicSourceProviders.remove(token)
    }

    internal fun registerSourceAnchor(
        token: Any,
        bookId: Long,
        hasPageBlock: Boolean,
        coordinates: LayoutCoordinates,
        isVisibleProvider: () -> Boolean,
    ) {
        val existing = sourceAnchors[token]
        if (existing != null && existing.bookId == bookId && existing.hasPageBlock == hasPageBlock) {
            existing.coordinates = coordinates
            existing.isVisibleProvider = isVisibleProvider
        } else {
            sourceAnchors[token] = CoverAnchorEntry(bookId, hasPageBlock, coordinates, isVisibleProvider)
        }
    }

    internal fun unregisterSourceAnchor(token: Any) {
        sourceAnchors.remove(token)
    }

    fun registerTargetAnchor(bookId: Long, coordinates: LayoutCoordinates) {
        targetCoverAnchor = bookId to coordinates
    }

    fun unregisterTargetAnchor(bookId: Long, coordinates: LayoutCoordinates) {
        val current = targetCoverAnchor ?: return
        if (current.first == bookId && current.second === coordinates) {
            targetCoverAnchor = null
        }
    }

    fun hasTargetAnchor(bookId: Long): Boolean {
        val current = targetCoverAnchor ?: return false
        return current.first == bookId && current.second.isAttached
    }

    fun resolveSourceRect(bookId: Long, fallbackSourceRect: Rect? = null): Rect? =
        resolveSource(bookId, fallbackSourceRect?.let { CoverFlightSource(it) })?.rect

    internal fun resolveSource(bookId: Long, fallbackSource: CoverFlightSource? = null): CoverFlightSource? {
        for (provider in dynamicSourceProviders.values) {
            val source = provider(bookId) ?: continue
            if (!source.rect.isEmpty) return source
        }
        val root = stageRootCoordinates ?: return fallbackSource
        if (!root.isAttached) return fallbackSource
        var bestVisible: CoverFlightSource? = null
        var fallback = fallbackSource
        for (entry in sourceAnchors.values) {
            if (entry.bookId != bookId) continue
            val coords = entry.coordinates
            if (!coords.isAttached) continue
            val rect = resolveUnrotatedRectInRoot(root, coords) ?: continue
            if (entry.isVisibleProvider()) {
                bestVisible = CoverFlightSource(rect, entry.hasPageBlock)
            } else if (fallback == null) {
                fallback = CoverFlightSource(rect, entry.hasPageBlock)
            }
        }
        return bestVisible ?: fallback
    }

    fun resolveTargetRect(
        bookId: Long,
        stageSize: IntSize,
        aspectRatio: Float,
    ): Rect {
        val root = stageRootCoordinates
        val target = targetCoverAnchor
        if (root != null && root.isAttached && target != null && target.first == bookId && target.second.isAttached) {
            val rect = root.localBoundingBoxOf(target.second, clipBounds = false)
            if (rect.width > 0f && rect.height > 0f) return rect
        }
        return computeCenteredCoverRect(stageSize, aspectRatio)
    }
}

private class SourceRectLatch(var rect: Rect?)

/**
 * 纯 GPU 合成封面飞书层：按目标尺寸一次性测量，逐帧位移/缩放/等比反拉伸补偿与圆角裁剪全在 graphicsLayer 完成（0 Measure / 0 Layout）。
 */
@Composable
internal fun CoverFlightOverlay(
    bookId: Long,
    book: Book?,
    coverBitmap: ImageBitmap?,
    skeuomorphicCover: Boolean,
    coordinator: CoverFlightCoordinator,
    fallbackSourceRect: Rect?,
    freezeSourceRect: Boolean,
    stageSize: IntSize,
    expandProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val coverAspectRatio = remember(coverBitmap) {
        coverBitmap?.let { it.width.toFloat() / it.height.toFloat() } ?: BUNKOBON_ASPECT_RATIO
    }
    val baseShape = bookCoverShape(skeuomorphicCover)
    val cutEdgeColor = coverCutEdgeColor(MaterialTheme.colorScheme.isDark)
    val density = LocalDensity.current
    val initialTargetRect = remember(bookId, stageSize, coverAspectRatio) {
        coordinator.resolveTargetRect(bookId, stageSize, coverAspectRatio)
    }
    val fixedWidthDp = with(density) { initialTargetRect.width.coerceAtLeast(1f).toDp() }
    val fixedHeightDp = with(density) { initialTargetRect.height.coerceAtLeast(1f).toDp() }
    val openingSourceLatch = remember(bookId, fallbackSourceRect) { SourceRectLatch(fallbackSourceRect) }
    val hasCoverBitmap = coverBitmap != null

    fun resolveFlightFrame(progress: Float): CoverFlightFrame {
        val targetRect = coordinator.resolveTargetRect(bookId, stageSize, coverAspectRatio)
        val sourceRect = if (freezeSourceRect) {
            val latched = openingSourceLatch.rect
            if (latched != null) {
                latched
            } else {
                val resolved = coordinator.resolveSourceRect(bookId)
                if (resolved != null) {
                    openingSourceLatch.rect = resolved
                    resolved
                } else {
                    targetRect.scaleCentered(BookCoverTransitionDefaults.FALLBACK_SOURCE_SCALE)
                }
            }
        } else {
            coordinator.resolveSourceRect(bookId, fallbackSourceRect)
                ?: targetRect.scaleCentered(BookCoverTransitionDefaults.FALLBACK_SOURCE_SCALE)
        }

        val left = lerp(sourceRect.left, targetRect.left, progress)
        val top = lerp(sourceRect.top, targetRect.top, progress)
        val width = lerp(sourceRect.width, targetRect.width, progress).coerceAtLeast(1f)
        val height = lerp(sourceRect.height, targetRect.height, progress).coerceAtLeast(1f)
        return CoverFlightFrame(
            sourceRect = sourceRect,
            targetRect = targetRect,
            left = left,
            top = top,
            width = width,
            height = height,
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .size(fixedWidthDp, fixedHeightDp)
                .graphicsLayer {
                    val progress = expandProgressProvider().coerceIn(0f, 1f)
                    val frame = resolveFlightFrame(progress)

                    val layerScaleX = frame.width / size.width.coerceAtLeast(1f)
                    val layerScaleY = frame.height / size.height.coerceAtLeast(1f)
                    val compensation = if (hasCoverBitmap) {
                        computeCoverContentCompensation(
                            frameWidth = frame.width,
                            frameHeight = frame.height,
                            targetWidth = frame.targetRect.width,
                            targetHeight = frame.targetRect.height,
                        )
                    } else {
                        CoverContentCompensation.Identity
                    }

                    transformOrigin = TransformOrigin(0f, 0f)
                    translationX = frame.left
                    translationY = frame.top
                    scaleX = layerScaleX
                    scaleY = layerScaleY

                    val cornerShape = resolveScaledCoverCornerShape(
                        baseShape = baseShape,
                        sourceSize = Size(
                            frame.sourceRect.width.coerceAtLeast(1f),
                            frame.sourceRect.height.coerceAtLeast(1f),
                        ),
                        density = this,
                        expandProgress = progress,
                        scaleX = layerScaleX,
                        scaleY = layerScaleY,
                    )
                    if (cornerShape != null) {
                        shape = cornerShape
                        clip = true
                    } else if (compensation.needsViewportClip) {
                        shape = RectangleShape
                        clip = true
                    } else {
                        shape = RectangleShape
                        clip = false
                    }
                }
                .coverLighting(baseShape, cutEdgeColor, skeuomorphicCover, expandProgressProvider)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (!hasCoverBitmap) {
                            scaleX = 1f
                            scaleY = 1f
                            return@graphicsLayer
                        }
                        val progress = expandProgressProvider().coerceIn(0f, 1f)
                        val frame = resolveFlightFrame(progress)
                        val compensation = computeCoverContentCompensation(
                            frameWidth = frame.width,
                            frameHeight = frame.height,
                            targetWidth = frame.targetRect.width,
                            targetHeight = frame.targetRect.height,
                        )
                        transformOrigin = TransformOrigin.Center
                        scaleX = compensation.scaleX
                        scaleY = compensation.scaleY
                    }
            ) {
                CoverFlightArtworkContent(bookId = bookId, book = book, coverBitmap = coverBitmap)
            }
        }
    }
}

@Stable
internal class BookOpen3DFlight(
    val skeuomorphicCover: Boolean,
    val sheetCount: () -> Int,
    val source: CoverFlightSource,
    stageSize: IntSize,
    expandProgress: () -> Float,
    resolveSource: () -> CoverFlightSource,
) {
    val shape = bookCoverShape(skeuomorphicCover)
    val hasPageBlock = skeuomorphicCover && source.hasPageBlock
    val frame by derivedStateOf {
        computeBookOpen3DFrame(expandProgress(), resolveSource(), stageSize)
    }
}

internal data class BookOpen3DFrame(
    val source: CoverFlightSource,
    val rotationZ: Float,
    val bookBounds: Rect,
    val rectProgress: Float,
    val width: Float,
    val height: Float,
    val rotationY: Float,
    val isBackFace: Boolean,
    val coverLeafAlpha: Float,
    val coverShadeAlpha: Float,
    val castShadowAlpha: Float,
    val shadowOffsetFraction: Float,
    val spineAlpha: Float,
    val scrimAlpha: Float,
) {
    val left: Float get() = bookBounds.left
    val top: Float get() = bookBounds.top
}

internal fun computeCoverCropCompensation(
    frameWidth: Float,
    frameHeight: Float,
    imageAspectRatio: Float,
): CoverContentCompensation {
    val safeW = frameWidth.coerceAtLeast(1f)
    val safeH = frameHeight.coerceAtLeast(1f)
    val safeImageRatio = imageAspectRatio.coerceAtLeast(BookCoverTransitionDefaults.MIN_ASPECT_RATIO)
    val frameRatio = (safeW / safeH).coerceAtLeast(BookCoverTransitionDefaults.MIN_ASPECT_RATIO)
    return if (safeImageRatio > frameRatio) {
        CoverContentCompensation(scaleX = safeImageRatio / frameRatio, scaleY = 1f)
    } else {
        CoverContentCompensation(scaleX = 1f, scaleY = frameRatio / safeImageRatio)
    }
}

internal fun computeBookOpen3DFrame(
    expandProgress: Float,
    source: CoverFlightSource,
    stageSize: IntSize,
): BookOpen3DFrame {
    val sourceRect = source.faceRect
    val p = expandProgress.coerceIn(0f, 1f)
    val targetW = stageSize.width.toFloat().coerceAtLeast(1f)
    val targetH = stageSize.height.toFloat().coerceAtLeast(1f)

    val flipStart = BookCoverTransitionDefaults.BOOK_OPEN_FLIP_START_PROGRESS
    val flipEnd = BookCoverTransitionDefaults.BOOK_OPEN_FLIP_END_PROGRESS
    val flipProgress = ((p - flipStart) / (flipEnd - flipStart)).coerceIn(0f, 1f)
    val rotationY = BookCoverTransitionDefaults.BOOK_OPEN_MAX_ROTATION_DEG * flipProgress
    val backThreshold = BookCoverTransitionDefaults.BOOK_OPEN_BACKFACE_THRESHOLD_DEG
    val isBackFace = rotationY < backThreshold

    val coverLeafAlpha = if (isBackFace) {
        val tailRange = (backThreshold - BookCoverTransitionDefaults.BOOK_OPEN_MAX_ROTATION_DEG).coerceAtLeast(1f)
        val tailT = ((backThreshold - rotationY) / tailRange).coerceIn(0f, 1f)
        (1f - tailT).coerceIn(0f, 1f)
    } else {
        1f
    }

    val frontTurnRatio = (abs(rotationY) / abs(backThreshold)).coerceIn(0f, 1f)
    val coverShadeAlpha = frontTurnRatio * BookCoverTransitionDefaults.BOOK_OPEN_COVER_SHADE_MAX_ALPHA
    val shadowStrength = 4f * frontTurnRatio * (1f - frontTurnRatio)
    val shadowOffset = cos(frontTurnRatio * (Math.PI / 2)).toFloat()

    val left = lerp(sourceRect.left, 0f, p)
    val top = lerp(sourceRect.top, 0f, p)
    return BookOpen3DFrame(
        source = source,
        rotationZ = source.rotationZ * (1f - p) * (1f - p),
        bookBounds = Rect(left, top, lerp(source.rect.right, targetW, p), lerp(source.rect.bottom, targetH, p)),
        rectProgress = p,
        width = lerp(sourceRect.width, targetW, p).coerceAtLeast(1f),
        height = lerp(sourceRect.height, targetH, p).coerceAtLeast(1f),
        rotationY = rotationY,
        isBackFace = isBackFace,
        coverLeafAlpha = coverLeafAlpha,
        coverShadeAlpha = coverShadeAlpha,
        castShadowAlpha = shadowStrength * BookCoverTransitionDefaults.BOOK_OPEN_CAST_SHADOW_MAX_ALPHA,
        shadowOffsetFraction = shadowOffset,
        spineAlpha = (1f - p) * BookCoverTransitionDefaults.BOOK_OPEN_SPINE_CREASE_ALPHA,
        scrimAlpha = 4f * p * (1f - p) * BookCoverTransitionDefaults.BOOK_OPEN_SCRIM_MAX_ALPHA,
    )
}

// 在舞台坐标系中绕整本书的中心旋转，封面绕书脊的 Y 轴翻转保留在内层。
private fun Modifier.bookTilt(flight: BookOpen3DFlight): Modifier {
    if (flight.source.rotationZ == 0f) return this
    return graphicsLayer {
        val frame = flight.frame
        val center = frame.bookBounds.center
        transformOrigin = TransformOrigin(center.x / size.width.coerceAtLeast(1f), center.y / size.height.coerceAtLeast(1f))
        rotationZ = frame.rotationZ
    }
}

@Composable
internal fun BookOpen3DBackdrop(
    flight: BookOpen3DFlight,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize().drawBehind {
            drawRect(Color.Black, alpha = flight.frame.scrimAlpha)
        }.bookTilt(flight),
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        if (flight.hasPageBlock) {
            val sprite = flight.source.sprite
            val isRtl = sprite == null && LocalLayoutDirection.current == LayoutDirection.Rtl
            val blockSize = with(LocalDensity.current) {
                val depth = PageBlockDepth.toPx()
                val face = flight.source.faceRect
                (sprite?.size?.toSize() ?: Size(face.width + depth, face.height + depth)).toDpSize()
            }
            Box(
                modifier = Modifier
                    .size(blockSize)
                    .graphicsLayer {
                        val frame = flight.frame
                        val depth = if (sprite == null) PageBlockDepth.toPx() * (1f - frame.rectProgress) else 0f
                        transformOrigin = TransformOrigin(0f, 0f)
                        translationX = if (isRtl) frame.left - depth else frame.left
                        translationY = frame.top
                        scaleX = (frame.bookBounds.width + depth) / size.width
                        scaleY = (frame.bookBounds.height + depth) / size.height
                        alpha = 1f - frame.rectProgress
                    }
                    .pageBlock(isDark = MaterialTheme.colorScheme.isDark),
            )
        }
    }
}

internal fun Modifier.bookOpen3DPage(flight: BookOpen3DFlight?): Modifier {
    if (flight == null) return this
    return bookTilt(flight).graphicsLayer {
        applyBookFrame(flight.frame, flight.shape, isLeaf = false)
    }.drawWithCache {
        val spineWidth = size.width * BookCoverTransitionDefaults.BOOK_OPEN_SPINE_CREASE_WIDTH_FRACTION
        val spine = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), endX = spineWidth)
        onDrawWithContent {
            drawContent()
            drawRect(spine, alpha = flight.frame.spineAlpha)
        }
    }.graphicsLayer {
        val frame = flight.frame
        val compensation = computeCoverContentCompensation(frame.width, frame.height, size.width, size.height)
        scaleX = compensation.scaleX
        scaleY = compensation.scaleY
    }
}

private fun GraphicsLayerScope.applyBookFrame(
    frame: BookOpen3DFrame,
    baseShape: RoundedCornerShape,
    isLeaf: Boolean,
) {
    scaleX = frame.width / size.width.coerceAtLeast(1f)
    scaleY = frame.height / size.height.coerceAtLeast(1f)
    transformOrigin = TransformOrigin(0f, 0.5f)
    translationX = frame.left
    translationY = frame.top + (frame.height - size.height) * 0.5f
    if (isLeaf) {
        rotationY = frame.rotationY
        cameraDistance = BookCoverTransitionDefaults.BOOK_OPEN_CAMERA_DISTANCE_FACTOR * density
        alpha = frame.coverLeafAlpha
    }
    val source = frame.source
    val spriteScale = source.sprite?.let { source.rect.width / it.size.width } ?: 1f
    shape = resolveScaledCoverCornerShape(
        baseShape = baseShape,
        sourceSize = source.faceRect.size,
        radiusScale = spriteScale,
        density = this,
        expandProgress = frame.rectProgress,
        scaleX = scaleX,
        scaleY = scaleY,
    ) ?: RectangleShape
    clip = true
}

@Composable
internal fun BookOpen3DFlightOverlay(
    bookId: Long,
    book: Book?,
    coverBitmap: ImageBitmap?,
    pageBackgroundColor: Color,
    flight: BookOpen3DFlight,
    modifier: Modifier = Modifier,
) {
    val backFaceColor = remember(pageBackgroundColor) {
        lerpColor(pageBackgroundColor, Color.Gray, 0.10f)
    }
    // 程序化封面按书架原尺寸排版，保留小尺寸下的字形和换行。
    val leafSize = if (coverBitmap == null) {
        val faceSize = flight.source.sprite?.faceSize?.toSize() ?: flight.source.faceRect.size
        with(LocalDensity.current) { Modifier.size(faceSize.toDpSize()) }
    } else {
        Modifier.fillMaxSize()
    }
    Box(
        modifier = modifier.fillMaxSize().bookTilt(flight).turningBookSheets(flight, pageBackgroundColor),
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        Box(
            modifier = leafSize.graphicsLayer { applyBookFrame(flight.frame, flight.shape, isLeaf = true) },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (flight.frame.isBackFace) 0f else 1f }
                    .background(MaterialTheme.colorScheme.surfaceBright)
                    .shelfCoverFace(flight, artworkReady = coverBitmap != null || (book != null && book.coverPath.isNullOrBlank()))
                    .coverLighting(flight.shape, coverCutEdgeColor(MaterialTheme.colorScheme.isDark), flight.skeuomorphicCover) {
                        flight.frame.rotationY / BookCoverTransitionDefaults.BOOK_OPEN_BACKFACE_THRESHOLD_DEG
                    },
            ) {
                CoverFlightArtworkContent(bookId, book, coverBitmap, flight)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = flight.frame.coverShadeAlpha }
                    .background(Color.Black),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (flight.frame.isBackFace) 1f else 0f }
                    .background(backFaceColor),
            )
        }
    }
}

private fun Modifier.shelfCoverFace(flight: BookOpen3DFlight, artworkReady: Boolean): Modifier {
    val sprite = flight.source.sprite ?: return this
    val image = sprite.image ?: return this
    return drawWithCache {
        val destination = IntSize(size.width.toInt(), size.height.toInt())
        onDrawWithContent {
            val frame = flight.frame
            val alpha = if (artworkReady) computeCoverSourceBaseAlpha(frame.rectProgress) else 1f
            if (alpha < 1f) drawContent()
            if (alpha > 0f) {
                drawImage(image, srcSize = sprite.faceSize, dstSize = destination, alpha = alpha)
            }
        }
    }
}

internal fun countPrecedingBookSheets(
    chapterIndex: Int,
    isCoverChapter: (Int) -> Boolean,
    cachedPages: (Int) -> Int?,
): Int {
    val limit = BookCoverTransitionDefaults.BOOK_OPEN_MAX_SHEETS
    var sheets = 0
    for (chapter in 0 until chapterIndex) {
        if (sheets >= limit) break
        if (!isCoverChapter(chapter)) sheets += (cachedPages(chapter) ?: 1).coerceIn(1, limit)
    }
    return sheets.coerceAtMost(limit)
}

internal fun computeBookSheetCurl(frame: BookOpen3DFrame, index: Int): CurlGeometry {
    val fraction = index.toFloat() / (BookCoverTransitionDefaults.BOOK_OPEN_MAX_SHEETS - 1)
    val depth = fraction * sqrt(fraction)
    val start = lerp(
        BookCoverTransitionDefaults.BOOK_OPEN_FLIP_START_PROGRESS,
        BookCoverTransitionDefaults.BOOK_OPEN_LAST_SHEET_START,
        depth,
    )
    val end = lerp(BookCoverTransitionDefaults.BOOK_OPEN_FIRST_SHEET_END, 1f, depth)
    val turn = ((frame.rectProgress - start) / (end - start)).coerceIn(0f, 1f)
    // 书脊固定，纸张绕书脊旋转时的水平投影决定揭开宽度。
    val reveal = 1f - cos(turn * (Math.PI / 2)).toFloat()
    return PageTurnMath.computeCurlGeometry(
        viewportWidth = frame.width,
        viewportHeight = frame.height,
        visualRevealFraction = reveal,
        fromRightEdge = true,
        anchorYFraction = BookCoverTransitionDefaults.BOOK_OPEN_SHEET_ANCHOR,
    )
}

private fun Modifier.turningBookSheets(flight: BookOpen3DFlight, paper: Color): Modifier = drawWithCache {
    val path = Path()
    val dark = paper.luminance() < 0.5f
    val base = lerpColor(paper, Color.Gray, if (dark) 0.20f else 0.06f)
    val surface = Brush.horizontalGradient(
        0f to lerpColor(base, Color.Black, 0.23f),
        0.32f to base,
        0.72f to lerpColor(base, Color.White, if (dark) 0.08f else 0.25f),
        0.96f to base,
        1f to lerpColor(base, Color.Black, 0.15f),
        endX = 1f,
    )
    val shadow = Brush.horizontalGradient(
        listOf(Color.Black, Color.Black.copy(alpha = 0.28f), Color.Transparent),
        endX = 1f,
    )
    onDrawBehind {
        val frame = flight.frame
        if (frame.rectProgress <= BookCoverTransitionDefaults.BOOK_OPEN_FLIP_START_PROGRESS || frame.rectProgress >= 1f) {
            return@onDrawBehind
        }
        translate(frame.left, frame.top) {
            val lastSheet = BookCoverTransitionDefaults.BOOK_OPEN_MAX_SHEETS - 1
            val firstSheet = BookCoverTransitionDefaults.BOOK_OPEN_MAX_SHEETS - flight.sheetCount()
            for (index in lastSheet downTo firstSheet) {
                val curl = computeBookSheetCurl(frame, index)
                if (curl.visualRevealFraction >= 1f) break
                if (index == lastSheet || curl.visualRevealFraction > 0f) {
                    drawBookSheet(frame.height, curl, path, surface)
                }
            }
            if (frame.castShadowAlpha > 0f) {
                drawBookCoverShadow(frame, shadow)
            }
        }
    }
}

private fun DrawScope.drawBookSheet(height: Float, curl: CurlGeometry, path: Path, surface: Brush) {
    val width = curl.edgeXAt(height * 0.5f)
    if (width <= 0f) return
    val top = curl.edgeXAt(0f) / width
    val bottom = curl.edgeXAt(height).coerceAtLeast(0f) / width
    val lift = minOf(curl.radius, width * 0.25f)
    val bow = lift / width
    path.rewind()
    path.moveTo(0f, 0f)
    path.cubicTo(0.28f, -lift, 0.70f, -lift * 1.65f, top, -lift * 0.76f)
    path.quadraticTo(1f - bow * 1.6f, height * 0.5f, bottom, height + lift * 0.8f)
    path.cubicTo(0.72f, height + lift * 1.75f, 0.25f, height + lift, 0f, height)
    path.close()

    scale(width, 1f, Offset.Zero) {
        if (lift > 0f) {
            clipRect(left = bottom - bow, right = top + bow, top = 0f, bottom = height) {
                translate(left = bow * 0.50f) { drawPath(path, Color.Black, alpha = 0.05f * curl.shadowStrength) }
                translate(left = bow * 0.20f) { drawPath(path, Color.Black, alpha = 0.11f * curl.shadowStrength) }
            }
        }
        drawPath(path, surface)
    }
}

private fun DrawScope.drawBookCoverShadow(frame: BookOpen3DFrame, shadow: Brush) {
    val width = frame.width * BookCoverTransitionDefaults.BOOK_OPEN_CAST_SHADOW_WIDTH_FRACTION
    clipRect(right = frame.width, bottom = frame.height) {
        translate(left = frame.width * frame.shadowOffsetFraction) {
            scale(width, 1f, Offset.Zero) {
                drawRect(shadow, size = Size(1f, frame.height), alpha = frame.castShadowAlpha)
            }
        }
    }
}

@Composable
private fun CoverFlightArtworkContent(
    bookId: Long,
    book: Book?,
    coverBitmap: ImageBitmap?,
    flight: BookOpen3DFlight? = null,
) {
    when {
        coverBitmap != null -> {
            val bitmapModifier = if (flight == null) {
                Modifier
            } else {
                val aspectRatio = coverBitmap.width.toFloat() / coverBitmap.height
                Modifier.graphicsLayer {
                    val frame = flight.frame
                    val comp = computeCoverCropCompensation(frame.width, frame.height, aspectRatio)
                    scaleX = comp.scaleX
                    scaleY = comp.scaleY
                }
            }
            Image(
                bitmap = coverBitmap,
                contentDescription = book?.title,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize().then(bitmapModifier),
            )
        }
        book != null -> {
            val formattedAuthor = rememberFormattedCreatorList(book.authors)
            BookCoverArtwork(
                title = book.title,
                author = formattedAuthor,
                bookId = bookId,
                coverPath = book.coverPath,
                shape = RectangleShape,
                drawLighting = false,
                enforceAspectRatio = false,
                crossfadeMillis = 0,
                modifier = Modifier.fillMaxSize(),
            )
        }
        else -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
        }
    }
}

private data class CoverFlightFrame(
    val sourceRect: Rect,
    val targetRect: Rect,
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
)

internal data class CoverContentCompensation(
    val scaleX: Float,
    val scaleY: Float,
) {
    val needsViewportClip: Boolean
        get() = abs(scaleX - 1f) > BookCoverTransitionDefaults.ASPECT_CLIP_EPSILON ||
            abs(scaleY - 1f) > BookCoverTransitionDefaults.ASPECT_CLIP_EPSILON

    companion object {
        val Identity = CoverContentCompensation(scaleX = 1f, scaleY = 1f)
    }
}

/**
 * 抵消外层视口非等比缩放导致的图片拉伸：起飞态等价于书架 `ContentScale.Crop`，落位态无缝收敛为 `ContentScale.Fit`。
 */
internal fun computeCoverContentCompensation(
    frameWidth: Float,
    frameHeight: Float,
    targetWidth: Float,
    targetHeight: Float,
): CoverContentCompensation {
    val safeTargetW = targetWidth.coerceAtLeast(1f)
    val safeTargetH = targetHeight.coerceAtLeast(1f)
    val scaleToTargetX = (frameWidth.coerceAtLeast(1f) / safeTargetW)
        .coerceAtLeast(BookCoverTransitionDefaults.MIN_LAYER_SCALE)
    val scaleToTargetY = (frameHeight.coerceAtLeast(1f) / safeTargetH)
        .coerceAtLeast(BookCoverTransitionDefaults.MIN_LAYER_SCALE)
    val uniformScale = max(scaleToTargetX, scaleToTargetY)
    return CoverContentCompensation(
        scaleX = uniformScale / scaleToTargetX,
        scaleY = uniformScale / scaleToTargetY,
    )
}

/**
 * 临界阻尼弹簧无过冲速度限幅：向目标运动时满足 `|v0| <= sqrt(k) * |x0 - target|`，杜绝松手越界回弹。
 */
internal fun clampNoOvershootVelocity(
    start: Float,
    target: Float,
    velocity: Float,
    stiffness: Float,
): Float {
    val distance = target - start
    if (distance == 0f) return 0f
    val omega = sqrt(stiffness.coerceAtLeast(1f))
    val maxTowardsTarget = omega * abs(distance)
    return if (distance > 0f && velocity > maxTowardsTarget) {
        maxTowardsTarget
    } else if (distance < 0f && velocity < -maxTowardsTarget) {
        -maxTowardsTarget
    } else {
        velocity
    }
}

private fun resolveUnrotatedRectInRoot(
    root: LayoutCoordinates,
    coords: LayoutCoordinates,
): Rect? {
    val size = coords.size
    if (size.width <= 0 || size.height <= 0) return null
    val w = size.width.toFloat()
    val h = size.height.toFloat()
    val topLeft = root.localPositionOf(coords, Offset.Zero)
    val topRight = root.localPositionOf(coords, Offset(w, 0f))
    val bottomLeft = root.localPositionOf(coords, Offset(0f, h))
    val bottomRight = root.localPositionOf(coords, Offset(w, h))
    val actualW = (topRight - topLeft).getDistance()
    val actualH = (bottomLeft - topLeft).getDistance()
    if (actualW <= 0f || actualH <= 0f) return null
    val centerX = (topLeft.x + bottomRight.x) * 0.5f
    val centerY = (topLeft.y + bottomRight.y) * 0.5f
    return Rect(
        left = centerX - actualW * 0.5f,
        top = centerY - actualH * 0.5f,
        right = centerX + actualW * 0.5f,
        bottom = centerY + actualH * 0.5f,
    )
}

private data class CoverAnchorElement(
    val bookId: Long,
    val hasPageBlock: Boolean,
) : ModifierNodeElement<CoverAnchorNode>() {
    override fun create(): CoverAnchorNode = CoverAnchorNode(this)

    override fun update(node: CoverAnchorNode) {
        node.update(this)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "coverAnchor"
        properties["bookId"] = bookId
    }
}

private class CoverAnchorNode(
    private var anchor: CoverAnchorElement,
) : Modifier.Node(), GlobalPositionAwareModifierNode, CompositionLocalConsumerModifierNode {
    private var registeredCoordinator: CoverFlightCoordinator? = null
    private var lastCoordinates: LayoutCoordinates? = null

    fun update(anchor: CoverAnchorElement) {
        if (this.anchor == anchor) return
        this.anchor = anchor
        val coords = lastCoordinates
        if (isAttached && coords != null && coords.isAttached) {
            register(coords)
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        lastCoordinates = coordinates
        register(coordinates)
    }

    override fun onDetach() {
        registeredCoordinator?.unregisterSourceAnchor(this)
        registeredCoordinator = null
        lastCoordinates = null
    }

    private fun register(coordinates: LayoutCoordinates) {
        val coordinator = currentValueOf(LocalCoverFlightCoordinator)
        if (registeredCoordinator != null && registeredCoordinator !== coordinator) {
            registeredCoordinator?.unregisterSourceAnchor(this)
        }
        registeredCoordinator = coordinator
        if (coordinator != null) {
            val isVisibleProvider = currentValueOf(LocalCoverAnchorVisibleProvider)
            coordinator.registerSourceAnchor(this, anchor.bookId, anchor.hasPageBlock, coordinates, isVisibleProvider)
        }
    }
}

internal fun computeCoverSourceBaseAlpha(expandProgress: Float): Float {
    val bookshelfProgress = (1f - expandProgress).coerceIn(0f, 1f)
    val start = BookCoverTransitionDefaults.SOURCE_REVEAL_START_PROGRESS
    if (bookshelfProgress <= start) return 0f
    val t = (bookshelfProgress - start) / (1f - start)
    return (t * t).coerceIn(0f, 1f)
}

internal fun computeCoverCornerFactor(expandProgress: Float): Float {
    val remaining = 1f - expandProgress.coerceIn(0f, 1f)
    return remaining * remaining
}

/**
 * 将屏幕空间的渐进目标圆角按图层缩放比逆向换算到未缩放的图层局部坐标，
 * 使 GPU 施加 [scaleX]/[scaleY] 后屏幕上呈现出平滑且无纵横比畸变的真实圆角。
 */
internal fun resolveScaledCoverCornerShape(
    baseShape: RoundedCornerShape,
    sourceSize: Size,
    density: Density,
    expandProgress: Float,
    scaleX: Float,
    scaleY: Float,
    radiusScale: Float = 1f,
): ScaledCoverCornerShape? {
    val factor = computeCoverCornerFactor(expandProgress) * radiusScale
    if (factor <= 0f) return null

    val topStartPx = baseShape.topStart.toPx(sourceSize, density) * factor
    val topEndPx = baseShape.topEnd.toPx(sourceSize, density) * factor
    val bottomEndPx = baseShape.bottomEnd.toPx(sourceSize, density) * factor
    val bottomStartPx = baseShape.bottomStart.toPx(sourceSize, density) * factor

    if (maxOf(topStartPx, topEndPx, bottomEndPx, bottomStartPx) <= BookCoverTransitionDefaults.MIN_CLIP_RADIUS_PX) {
        return null
    }

    val invScaleX = 1f / scaleX.coerceAtLeast(BookCoverTransitionDefaults.MIN_LAYER_SCALE)
    val invScaleY = 1f / scaleY.coerceAtLeast(BookCoverTransitionDefaults.MIN_LAYER_SCALE)
    return ScaledCoverCornerShape(
        topStartX = topStartPx * invScaleX,
        topStartY = topStartPx * invScaleY,
        topEndX = topEndPx * invScaleX,
        topEndY = topEndPx * invScaleY,
        bottomEndX = bottomEndPx * invScaleX,
        bottomEndY = bottomEndPx * invScaleY,
        bottomStartX = bottomStartPx * invScaleX,
        bottomStartY = bottomStartPx * invScaleY,
    )
}

internal data class ScaledCoverCornerShape(
    val topStartX: Float,
    val topStartY: Float,
    val topEndX: Float,
    val topEndY: Float,
    val bottomEndX: Float,
    val bottomEndY: Float,
    val bottomStartX: Float,
    val bottomStartY: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val maxX = size.width * 0.5f
        val maxY = size.height * 0.5f
        val isLtr = layoutDirection == LayoutDirection.Ltr
        val topLeft = buildCornerRadius(
            x = if (isLtr) topStartX else topEndX,
            y = if (isLtr) topStartY else topEndY,
            maxX = maxX,
            maxY = maxY,
        )
        val topRight = buildCornerRadius(
            x = if (isLtr) topEndX else topStartX,
            y = if (isLtr) topEndY else topStartY,
            maxX = maxX,
            maxY = maxY,
        )
        val bottomRight = buildCornerRadius(
            x = if (isLtr) bottomEndX else bottomStartX,
            y = if (isLtr) bottomEndY else bottomStartY,
            maxX = maxX,
            maxY = maxY,
        )
        val bottomLeft = buildCornerRadius(
            x = if (isLtr) bottomStartX else bottomEndX,
            y = if (isLtr) bottomStartY else bottomEndY,
            maxX = maxX,
            maxY = maxY,
        )
        return Outline.Rounded(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                topLeftCornerRadius = topLeft,
                topRightCornerRadius = topRight,
                bottomRightCornerRadius = bottomRight,
                bottomLeftCornerRadius = bottomLeft,
            )
        )
    }

    private fun buildCornerRadius(x: Float, y: Float, maxX: Float, maxY: Float): CornerRadius {
        val cx = x.coerceIn(0f, maxX)
        val cy = y.coerceIn(0f, maxY)
        return if (abs(cx - cy) < BookCoverTransitionDefaults.CIRCULAR_RADIUS_EPSILON_PX) {
            CornerRadius((cx + cy) * 0.5f)
        } else {
            CornerRadius(cx, cy)
        }
    }
}

private fun computeCenteredCoverRect(
    stageSize: IntSize,
    aspectRatio: Float,
): Rect {
    val containerW = stageSize.width.toFloat().coerceAtLeast(1f)
    val containerH = stageSize.height.toFloat().coerceAtLeast(1f)
    val safeRatio = aspectRatio.coerceAtLeast(BookCoverTransitionDefaults.MIN_ASPECT_RATIO)
    val containerRatio = containerW / containerH
    val targetW: Float
    val targetH: Float
    if (safeRatio > containerRatio) {
        targetW = containerW
        targetH = containerW / safeRatio
    } else {
        targetH = containerH
        targetW = containerH * safeRatio
    }
    val left = (containerW - targetW) / 2f
    val top = (containerH - targetH) / 2f
    return Rect(left, top, left + targetW, top + targetH)
}
