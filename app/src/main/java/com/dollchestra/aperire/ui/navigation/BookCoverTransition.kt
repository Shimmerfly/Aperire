package com.dollchestra.aperire.ui.navigation

import androidx.compose.animation.core.FiniteAnimationSpec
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.ui.components.rememberFormattedCreatorList
import com.dollchestra.aperire.ui.components.book.BookCoverArtwork
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

internal object BookCoverTransitionDefaults {
    const val VISIBILITY_THRESHOLD = 0.001f
    const val PREDICTIVE_MIN_START_EXPAND = 0.05f
    const val PREDICTIVE_DT_MIN_SEC = 0.004f
    const val PREDICTIVE_DT_MAX_SEC = 0.1f
    const val PREDICTIVE_MAX_VELOCITY = 12f
    const val FALLBACK_SOURCE_SCALE = 0.42f
    const val SOURCE_REVEAL_START_PROGRESS = 0.70f
    const val MIN_ASPECT_RATIO = 0.1f
    const val NANOS_PER_SECOND = 1_000_000_000f
    const val MIN_LAYER_SCALE = 0.01f
    const val MIN_CLIP_RADIUS_PX = 0.1f
    const val CIRCULAR_RADIUS_EPSILON_PX = 0.05f

    // 高阻尼消除落位过冲，高刚度保证开书轻快起飞、退书临近卡片疾速吸入。
    val StateSpring: FiniteAnimationSpec<Float> = spring(
        dampingRatio = 0.90f,
        stiffness = 1800f,
        visibilityThreshold = VISIBILITY_THRESHOLD,
    )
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

fun Modifier.coverAnchor(bookId: Long?): Modifier =
    if (bookId == null) this else this then CoverAnchorElement(bookId = bookId)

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
        get() = (1f - expandProgress * 1.4f).coerceIn(0f, 1f)

    val navBarHideProgress: Float
        get() = (expandProgress * 1.3f).coerceIn(0f, 1f)

    val readerBackdropAlpha: Float
        get() = ((expandProgress - 0.10f) / 0.90f).coerceIn(0f, 1f)

    val coverBlurAlpha: Float
        get() = ((expandProgress - 0.15f) / 0.85f).coerceIn(0f, 1f)

    private var expandVelocity = 0f
    private var animationJob: Job? = null
    private var predictiveStartExpand = 1f
    private var lastPredictiveTimeNanos = 0L

    fun startOpening(
        needsComposeSettle: Boolean,
        onFinished: () -> Unit = {},
    ) {
        cancelAnimationJob()
        mode = Mode.Opening
        launchSpring(target = 1f, waitOneComposeFrame = needsComposeSettle) {
            mode = Mode.IdleOpen
            onFinished()
        }
    }

    fun startClosing(onFinished: () -> Unit = {}) {
        cancelAnimationJob()
        mode = Mode.Closing
        launchSpring(target = 0f, waitOneComposeFrame = false) {
            mode = Mode.IdleClosed
            onFinished()
        }
    }

    fun beginPredictiveBack() {
        cancelAnimationJob()
        mode = Mode.PredictiveBack
        predictiveStartExpand = expandProgress.coerceIn(BookCoverTransitionDefaults.PREDICTIVE_MIN_START_EXPAND, 1f)
        lastPredictiveTimeNanos = System.nanoTime()
    }

    fun updatePredictiveBack(progress: Float) {
        if (mode != Mode.PredictiveBack) return
        val clamped = progress.coerceIn(0f, 1f)
        val now = System.nanoTime()
        val dtSec = ((now - lastPredictiveTimeNanos) / BookCoverTransitionDefaults.NANOS_PER_SECOND).coerceIn(
            BookCoverTransitionDefaults.PREDICTIVE_DT_MIN_SEC,
            BookCoverTransitionDefaults.PREDICTIVE_DT_MAX_SEC,
        )
        val nextExpand = (predictiveStartExpand * (1f - clamped)).coerceIn(0f, 1f)
        val maxVel = BookCoverTransitionDefaults.PREDICTIVE_MAX_VELOCITY
        expandVelocity = ((nextExpand - expandProgress) / dtSec).coerceIn(-maxVel, maxVel)
        lastPredictiveTimeNanos = now
        expandProgress = nextExpand
    }

    fun commitPredictiveBack(onFinished: () -> Unit = {}) {
        startClosing(onFinished)
    }

    fun cancelPredictiveBack(onFinished: () -> Unit = {}) {
        startOpening(needsComposeSettle = false, onFinished = onFinished)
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
        onSettled: () -> Unit,
    ) {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val self = coroutineContext[Job]
            try {
                if (waitOneComposeFrame) {
                    withFrameNanos { }
                }
                animate(
                    initialValue = expandProgress,
                    targetValue = target,
                    initialVelocity = expandVelocity,
                    animationSpec = BookCoverTransitionDefaults.StateSpring,
                ) { value, velocity ->
                    expandProgress = value
                    expandVelocity = velocity
                }
                expandProgress = target
                expandVelocity = 0f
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

internal class CoverAnchorEntry(
    val bookId: Long,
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
    private val dynamicSourceProviders = LinkedHashMap<Any, (Long) -> Rect?>()
    private var targetCoverAnchor: Pair<Long, LayoutCoordinates>? = null

    fun registerDynamicSourceProvider(
        token: Any,
        provider: (Long) -> Rect?,
    ) {
        dynamicSourceProviders[token] = provider
    }

    fun unregisterDynamicSourceProvider(token: Any) {
        dynamicSourceProviders.remove(token)
    }

    internal fun registerSourceAnchor(
        token: Any,
        bookId: Long,
        coordinates: LayoutCoordinates,
        isVisibleProvider: () -> Boolean,
    ) {
        val existing = sourceAnchors[token]
        if (existing != null && existing.bookId == bookId) {
            existing.coordinates = coordinates
            existing.isVisibleProvider = isVisibleProvider
        } else {
            sourceAnchors[token] = CoverAnchorEntry(bookId, coordinates, isVisibleProvider)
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

    fun resolveSourceRect(bookId: Long): Rect? {
        for (provider in dynamicSourceProviders.values) {
            val rect = provider(bookId)
            if (rect != null && rect.width > 0f && rect.height > 0f) return rect
        }
        val root = stageRootCoordinates ?: return null
        if (!root.isAttached) return null
        var fallback: Rect? = null
        for (entry in sourceAnchors.values) {
            if (entry.bookId != bookId) continue
            val coords = entry.coordinates
            if (!coords.isAttached) continue
            val rect = root.localBoundingBoxOf(coords, clipBounds = false)
            if (rect.width <= 0f || rect.height <= 0f) continue
            if (entry.isVisibleProvider()) return rect
            if (fallback == null) fallback = rect
        }
        return fallback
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

/**
 * 纯 GPU 合成封面飞书层：按目标尺寸一次性测量，逐帧位移/缩放/圆角裁剪全在 graphicsLayer 完成（0 Measure / 0 Layout）。
 */
@Composable
internal fun CoverFlightOverlay(
    bookId: Long,
    book: Book?,
    coverBitmap: ImageBitmap?,
    skeuomorphicCover: Boolean,
    coordinator: CoverFlightCoordinator,
    fallbackSourceRect: Rect?,
    stageSize: IntSize,
    expandProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val coverAspectRatio = remember(coverBitmap) {
        coverBitmap?.let { it.width.toFloat() / it.height.toFloat() } ?: BUNKOBON_ASPECT_RATIO
    }
    val baseShape = bookCoverShape(skeuomorphicCover)
    val density = LocalDensity.current
    val initialTargetRect = remember(bookId, stageSize, coverAspectRatio) {
        coordinator.resolveTargetRect(bookId, stageSize, coverAspectRatio)
    }
    val fixedWidthDp = with(density) { initialTargetRect.width.coerceAtLeast(1f).toDp() }
    val fixedHeightDp = with(density) { initialTargetRect.height.coerceAtLeast(1f).toDp() }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .size(fixedWidthDp, fixedHeightDp)
                .graphicsLayer {
                    val progress = expandProgressProvider()
                    val targetRect = coordinator.resolveTargetRect(bookId, stageSize, coverAspectRatio)
                    val sourceRect = coordinator.resolveSourceRect(bookId)
                        ?: fallbackSourceRect
                        ?: targetRect.scaleCentered(BookCoverTransitionDefaults.FALLBACK_SOURCE_SCALE)

                    val left = lerp(sourceRect.left, targetRect.left, progress)
                    val top = lerp(sourceRect.top, targetRect.top, progress)
                    val width = lerp(sourceRect.width, targetRect.width, progress).coerceAtLeast(1f)
                    val height = lerp(sourceRect.height, targetRect.height, progress).coerceAtLeast(1f)

                    val layerScaleX = width / size.width.coerceAtLeast(1f)
                    val layerScaleY = height / size.height.coerceAtLeast(1f)

                    transformOrigin = TransformOrigin(0f, 0f)
                    translationX = left
                    translationY = top
                    scaleX = layerScaleX
                    scaleY = layerScaleY

                    val cornerShape = resolveScaledCoverCornerShape(
                        baseShape = baseShape,
                        sourceSize = Size(
                            sourceRect.width.coerceAtLeast(1f),
                            sourceRect.height.coerceAtLeast(1f),
                        ),
                        density = this,
                        expandProgress = progress,
                        scaleX = layerScaleX,
                        scaleY = layerScaleY,
                    )
                    if (cornerShape != null) {
                        shape = cornerShape
                        clip = true
                    } else {
                        shape = RectangleShape
                        clip = false
                    }
                }
        ) {
            when {
                coverBitmap != null -> {
                    Image(
                        bitmap = coverBitmap,
                        contentDescription = book?.title,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize(),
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
                        showSpineLine = false,
                        enforceAspectRatio = false,
                        crossfadeMillis = 0,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    )
                }
            }
        }
    }
}

private data class CoverAnchorElement(
    val bookId: Long,
) : ModifierNodeElement<CoverAnchorNode>() {
    override fun create(): CoverAnchorNode = CoverAnchorNode(bookId)

    override fun update(node: CoverAnchorNode) {
        node.update(bookId)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "coverAnchor"
        properties["bookId"] = bookId
    }
}

private class CoverAnchorNode(
    private var bookId: Long,
) : Modifier.Node(), GlobalPositionAwareModifierNode, CompositionLocalConsumerModifierNode {
    private var registeredCoordinator: CoverFlightCoordinator? = null
    private var lastCoordinates: LayoutCoordinates? = null

    fun update(bookId: Long) {
        if (this.bookId == bookId) return
        this.bookId = bookId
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
            coordinator.registerSourceAnchor(this, bookId, coordinates, isVisibleProvider)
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
): ScaledCoverCornerShape? {
    val factor = computeCoverCornerFactor(expandProgress)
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
